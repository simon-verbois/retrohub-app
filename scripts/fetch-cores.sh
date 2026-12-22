#!/usr/bin/env bash
# Downloads the libretro cores (buildbot nightly) and the Dolphin Sys folder, checks their
# SHA-256 against cores.lock (tracked) and puts them in app/src/main/jniLibs/<abi>/ (ignored by Git).
#
#   scripts/fetch-cores.sh            installs exactly the versions in cores.lock
#   scripts/fetch-cores.sh --update   takes the latest nightlies and rewrites cores.lock
#   scripts/fetch-cores.sh --check    fails unless every file of cores.lock is in the cache with the right
#                                     SHA-256 (no network, installs nothing): the release gate
#   scripts/fetch-cores.sh --check-buildbot  downloads everything again, ignoring the cache, and fails if the
#                                     buildbot no longer serves the versions of cores.lock (installs nothing)
#   scripts/fetch-cores.sh --cache-only  fills the cache from cores.lock without installing (CI image)
#
# The buildbot only keeps "latest": verified files are kept in a content-addressed cache
# (~/.cache/retrohub-android/cores) so builds can be reproduced exactly. The CI image is built from that
# cache, so neither a build nor a release needs the buildbot to still serve a
# locked version; only --update does.
# Variables: RETROHUB_ABIS (default "arm64-v8a x86_64").
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
lock="$root/cores.lock"
jni="$root/app/src/main/jniLibs"
assets="$root/app/src/main/assets"
cache="${XDG_CACHE_HOME:-$HOME/.cache}/retrohub-android/cores"
abis=(${RETROHUB_ABIS:-arm64-v8a x86_64})
# Same names as the RetroHub server (consoles.py) for X-Emulator-Core.
cores=(fceumm snes9x gambatte mgba genesis_plus_gx pcsx_rearmed swanstation melonds stella2014 parallel_n64 dolphin flycast azahar armsx2 ppsspp)
base="https://buildbot.libretro.com/nightly/android/latest"
dolphin_sys="https://buildbot.libretro.com/assets/system/Dolphin.zip"
update=false
check=false
verify=false
install_files=true
case "${1:-}" in
  --update) update=true ;;
  --check) verify=true; install_files=false ;;
  --check-buildbot) check=true; install_files=false ;;
  --cache-only) install_files=false ;;
  "") ;;
  *) echo "Usage: scripts/fetch-cores.sh [--update|--check|--check-buildbot|--cache-only]" >&2; exit 2 ;;
esac

tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
# A check never trusts what is already on disk: it asks the buildbot, like a clean CI job.
if [[ "$check" == true ]]; then cache="$tmp/cache"; fi
mkdir -p "$cache"
touch "$lock"

# The release gate: every locked file must be in the cache, intact. Nothing is downloaded.
if [[ "$verify" == true ]]; then
  missing=0
  while read -r key sha; do
    [[ -z "$key" ]] && continue
    if [[ ! -f "$cache/$sha" ]] || [[ "$(sha256sum "$cache/$sha" | cut -d' ' -f1)" != "$sha" ]]; then
      echo "✗ $key: $sha is not in the cache ($cache)." >&2
      missing=$((missing + 1))
    fi
  done <"$lock"
  if (( missing > 0 )); then
    echo "$missing locked file(s) missing from the cache. Restore them (scripts/fetch-cores.sh --cache-only while the buildbot still serves them, or a backup of the cache), or --update and test." >&2
    exit 1
  fi
  echo "cores.lock is covered by the cache ($(grep -c . "$lock") files)."
  exit 0
fi

locked() { awk -v k="$1" '$1 == k { print $2 }' "$lock"; }
record() {
  local key="$1" sha="$2"
  grep -v "^$key " "$lock" >"$tmp/lock" || true
  echo "$key $sha" >>"$tmp/lock"
  sort -o "$lock" "$tmp/lock"
}

# fetch <key> <url> <name in the zip, or empty> → path of the verified file in the cache
fetch() {
  local key="$1" url="$2" member="$3" expected
  expected="$(locked "$key")"
  if [[ -n "$expected" && "$update" == false && "$check" == false && -f "$cache/$expected" ]]; then
    echo "$cache/$expected"
    return
  fi
  curl -fsSL --retry 3 -o "$tmp/download" "$url"
  local file="$tmp/download"
  if [[ -n "$member" ]]; then
    rm -rf "$tmp/x" && mkdir "$tmp/x"
    unzip -q -o "$tmp/download" "$member" -d "$tmp/x"
    file="$tmp/x/$member"
  fi
  local sha
  sha="$(sha256sum "$file" | cut -d' ' -f1)"
  if [[ -n "$expected" && "$update" == false && "$sha" != "$expected" ]]; then
    echo "✗ $key: the nightly changed ($sha instead of $expected)." >&2
    if [[ "$check" == false ]]; then
      echo "  Run again with --update to take the new version, then test and commit cores.lock." >&2
      exit 1
    fi
    # fetch runs in a subshell: report through a file.
    echo "$key" >>"$tmp/changed"
  fi
  cp "$file" "$cache/$sha"
  if [[ "$check" == false ]]; then record "$key" "$sha"; fi
  echo "$cache/$sha"
}

for abi in "${abis[@]}"; do
  if [[ "$install_files" == true ]]; then mkdir -p "$jni/$abi"; fi
  for core in "${cores[@]}"; do
    # The new 3DS/PS2 cores are only published for Android ARM64.
    if [[ "$abi" != "arm64-v8a" && ( "$core" == "azahar" || "$core" == "armsx2" ) ]]; then continue; fi
    so="${core}_libretro_android.so"
    member="$so"
    [[ "$core" == "azahar" ]] && member="azahar_libretro.so"
    path="$(fetch "$abi/$core" "$base/$abi/$member.zip" "$member")"
    # Android only extracts "lib*.so" libraries.
    if [[ "$install_files" == true ]]; then install -m 644 "$path" "$jni/$abi/lib$so"; fi
    echo "✓ $abi/$core"
  done
done

if [[ "$install_files" == true ]]; then mkdir -p "$assets"; fi
path="$(fetch "dolphin-sys" "$dolphin_sys" "")"
if [[ "$install_files" == true ]]; then install -m 644 "$path" "$assets/dolphin-sys.zip"; fi
echo "✓ Dolphin Sys"

path="$(fetch "ppsspp-sys" "https://buildbot.libretro.com/assets/system/PPSSPP.zip" "")"
if [[ "$install_files" == true ]]; then install -m 644 "$path" "$assets/ppsspp-sys.zip"; fi
echo "✓ PPSSPP system assets"

if [[ -s "$tmp/changed" ]]; then
  echo "The buildbot no longer serves $(wc -l <"$tmp/changed") locked file(s): $(paste -sd' ' "$tmp/changed")." >&2
  echo "Run scripts/fetch-cores.sh --update, test the new cores, commit cores.lock (and rebuild the CI image)." >&2
  exit 1
fi
if [[ "$check" == true ]]; then echo "cores.lock is still served by the buildbot."; fi
