# Decisions

Choices made while setting up the project, with their reasons. The simplest option won whenever
nothing required otherwise.

## Platforms and technologies

- **Kotlin Multiplatform + Compose Multiplatform** (goal: Android and iOS, as fast and customisable
  as possible). Everything that is not platform-specific is shared: API, sync, Room KMP, emulation
  profiles and the whole interface, game screen included. Emulation goes through the
  `EmulatorEngine` interface: LibretroDroid on Android, a native libretro frontend on iOS
  (`docs/ios.md`).
- **Ktor (OkHttp engine on Android) instead of Retrofit**: Retrofit is not multiplatform. On
  Android, requests still go through OkHttp; kotlinx.serialization remains the format.
- **Manual injection** (`AppContainer`) rather than Hilt: one graph, simple, multiplatform.
- **Custom navigation** (`ui/nav/Navigation.kt`): a screen stack and sections driven by LB/RB and B;
  easier to make identical with a controller, touch and keyboard.
- **Room KMP with bundled SQLite**, same queries on Android, iOS and the test JVM.
- **Versions**: AGP 9.5.1, Gradle 9.9.0, Kotlin 2.4.21, KSP 2.3.13, Compose Multiplatform 1.12.2,
  Compose BOM 2026.09.00, Room 2.8.5, WorkManager 2.12.0, Ktor 3.6.1, OkHttp 5.5.1, Coil 3.6.3,
  LibretroDroid 0.14.0 (JitPack), checked on the Maven repositories on 10 November 2026.
- `minSdk 26`, `compileSdk`/`targetSdk 37` (latest stable API, platform `android-37.0`).
- Application ID `ovh.verbois.retrohub` (`.debug` for debug builds), after the instance's domain.

## Appearance

- Theme taken from the web's new design (the "sky" of `frontend/src/app/globals.css` and `Sky` in
  `shell.tsx`): blue gradient, glows, line ribbons, particles, glass and white text; the font is now Departure Mono (see UI typography below).
  The dark variant is the same sky at night. By default the app follows the phone; the system
  "remove animations" setting freezes the background.
- Landscape uses one permanent home on one left margin (the header's 20 dp): category chips on top
  (Catalogue, Favorites, Recent and consoles; pixel plaques, the selected one white with a spark and
  fixed in place: the row slides under it), the section title in capitals under it,
  then the selected category's covers, four at a time and without text (the selected one bigger).
  Everything about the selected game (console, title, year, play time, position, status) is in a
  framed panel on the right with the same top and bottom as the selected cover; the panel has no
  button, all actions are on the cover. Up and Down switch rows, Left and Right move inside the active
  row, LB/RB change console. Each category remembers its selected game. Catalogue is leftmost,
  followed by Recent, Favorites and then consoles in alphabetical order. Recent is selected at startup.
  Custom folders and the Downloads category are absent; storage stays in the profile tools. There are
  no tabs or separate library or folder pages.
- The Catalogue category has no covers: Down opens a page under the chips (`HomeCataloguePage`),
  PS5-Store style. The chips compact into the header beside the wordmark (`open` progress in
  `HomeLayout`), a row of console cards leads the whole-library grid, and Up
  from the first grid row scrolls back to the cards. A card opens that console's own
  catalogue page (`Route.CatalogueConsole`: « Catalogue » + console name as title, no console filter in its panel), a cover opens its game, Up from the cards or B closes the page.
- Controller hints are floating bubbles with no bar behind them (`HintBar`); screens still reserve
  `HintBarHeight` at the bottom so content does not end under them.
- Tapping the selected cover runs its main action; holding
  a cover, pressing the controller Options/Start button, or using the X shortcut opens a menu
  anchored to its artwork. Favorites and game actions live in that menu. Select also opens these
  actions in landscape instead of jumping to settings. The profile avatar opens account tools;
  the dedicated Home/Guide button retains its short menu press and long return-home gesture.
- Search, the catalogue, settings and save decisions open over Home. Portrait retains its vertical
  library and scrollable game details.
- Interface orientation is a local System, Portrait or Landscape preference, available from the
  first setup step and Display settings. Android applies it immediately and after activity restarts;
  game orientation keeps its existing independent defaults and console overrides.
- Android system bars stay hidden throughout the app. An edge swipe reveals them temporarily.
  The header groups local time and the phone battery; a controller battery appears only when
  Android reports a real capacity for an external game controller (API 31+), without Bluetooth
  scanning or a new permission.
- Little text: no explanatory sentence under settings or in cards; only values, states, errors and
  what a confirmation is about to change.
- Animated background optimised like the web: 24 frames per second at most, ribbons drawn once then
  moved, precomputed particles, no animated blur.

## Settings

- Game options use two columns on wide screens and one with narrow screens or large text.
  The header keeps the game artwork and title compact; rotation is a direct choice and destructive
  actions stay in a separate group with their existing confirmation.
- Settings place short selected values beside their labels on wide screens, retain stacked values
  for large text, and omit static explanatory paragraphs in device and console controls.
- The profile menu is a focusable popup over the current route. Opening it preserves the page,
  selection and scroll; Back, Start and outside clicks close it. Its background page continues
  receiving library updates while visible.

- Settings form a tree: **RetroHub account** (shared with the web), **This device**, **Consoles**
  (and each game's options), **About**.
- Only `cores` goes through `/account/preferences`, with a
  read-merge-write (GET then PUT of the whole object) so the web's keys are never erased. The
  account wins on every sync. A core is only sent if the web can run it. Volume, theme and
  controls stay specific to each device.
- The game language is a device setting in Language and region, never an account switch. Unless the
  player picks one, it is the phone's language. It sets the emulator menu language (French or
  English, the only two the core options map), the catalogue ordering (`prefer_language`, with the
  legacy `prefer_french` also sent so older servers do not put French first) and the version
  selected by default when a game has several.
- Parental control: only the SHA-256 of the code is kept; it protects the settings and the chosen
  games, on this device only.
- Touch controls: the in-game editor stores an offset and a scale per group (D-pad, buttons,
  shoulders, Start/Select), separately in portrait and landscape.
- Advanced options: the list comes from the running core (`retro_get_variable`); a choice is kept
  for the whole console and takes precedence over every other setting.
- Cheat codes are stored on the device, per game; the server has no field for them.
- Settings come in three levels: **This device** (global), then **each console**, then **each game**. A
  game stores only what it changes (`AppSettings.gameSettings`, keyed by the library game id, same
  fields as `ConsoleSettings`), and `ConsoleSettings.overlay` puts it over the console's: a set value
  replaces, an unset one is inherited. Lists and maps replace as a whole, and an empty one means "like
  the console", so a game cannot empty a console's turbo or remap. Putting a value back to the console's
  one drops the override. The launcher reads the console through `AppSettings.forGame`, so cores and
  profiles only see the merged result. A change made while playing goes where the value comes from
  (`withPlayChange`). Game settings are device-only: the server has no field for them.
- "What's new" reads the repository's `CHANGELOG.md`, bundled as is in the app, and is available
  from About settings. It does not open automatically at startup.

## Test emulator

- **docker-android dropped in favour of the SDK emulator**. On this workstation (Fedora, kernel
  7.1, rootless podman), the `budtmo/docker-android` image had two problems:
  - `sudo chown /dev/kvm` fails without root (could be worked around);
  - QEMU crashes (SIGSEGV) as soon as KVM is active, with emulators 37.2.12, 37.2.13 and 37.3.8,
    outside the container as well.
  - The trace points to the host's SwiftShader renderer. With `-gpu host` (the host's Intel GPU),
    the SDK emulator boots in 30 s.
  - Disabling unused guest Vulkan initially allowed multiple complete host-rendered runs, but
    a later run still crashed in gfxstream `TextureResize` (`strlen` on a missing GL context)
    after 32 tests. Guest Vulkan alone does not fix the host-driver failure.
  - The script now defaults to `-gpu swangle -feature -Vulkan`: ANGLE presents GLES through its
    software Vulkan backend. This differs from the legacy direct SwiftShader GLES path above.
    The exploratory `lavapipe` mode also selected `swangle` for GLES on emulator 37.2.13; the
    default names the GLES renderer explicitly. KVM remains enabled for CPU emulation.
  - `RETROHUB_EMULATOR_GPU=host` opts into hardware rendering; `lavapipe` is also available for
    diagnosis. `RETROHUB_EMULATOR_VULKAN=1` explicitly enables guest Vulkan for other workloads.
    See [Android's supported renderer modes](https://developer.android.com/studio/run/emulator-acceleration#accel-graphics)
    and [Vulkan troubleshooting](https://developer.android.com/studio/run/emulator-troubleshooting#vulkan).
  - UI test fixtures wait for the requested display configuration and stable resumed activity
    before installing Compose content. A rotation must not recreate an empty test activity after
    its composition was installed. All visibility, clipping and controller assertions remain.
  - Full suites run together; only the build-variant boundary restarts an owned CI emulator.
- Test device: API 35 x86_64 (Google APIs), Pixel 6 screen. The last free docker-android image
  stopped at API 34.
- CI (`scripts/ci.sh`) wipes the app's data on the project's single AVD `retrohub-app`; never link
  that emulator to a real account.
- Tests cut the network with `svc wifi/data disable`; `adb reverse` still reaches the backend, but
  the app believes it is offline, as on a real phone.

## Emulation

- Game rotation is stored per play-game ID on this device. Layout proportions and stylus input
  follow the chosen quarter turn. Touch controls keep their orientation.
- LibretroDroid 0.14.0 does not expose rotation in Kotlin. A small NDK adapter uses its exported
  libretro environment callback and preserves core geometry while changing the displayed aspect.
  This adapter is tied to that pinned host version; real melonDS tests check all four rotations,
  rendered proportions and maximum image size in debug and optimized builds.
- The adapter builds from source with NDK 27.2.12479018 and CMake 3.22.1, installed by
  `scripts/setup-sdk.sh`; no prebuilt application-specific native binary is kept in Git.

- Cores chosen to **share save states with the web** when the core exists on Android: fceumm,
  snes9x, gambatte, mgba, genesis_plus_gx, pcsx_rearmed, melonds, stella2014. They are the server's
  first EmulatorJS cores, so a state made on the web reloads on the phone.
- PlayStation: **pcsx_rearmed by default** (fastest on ARM, states shared with the web);
  **swanstation as an option**, with software rendering. Its OpenGL renderer needs a desktop
  context that LibretroDroid does not provide.
- Nintendo 64: `parallel_n64` (mupen64plus_next is not built for Android on the buildbot), with
  **Glide64 on GLES2 and HLE RSP**. The default ParaLLEl renderer requires Vulkan.
- DS: melonDS renders in software on Android and draws the screen layout itself
  (`melonds_screen_layout`). It follows the orientation: stacked in portrait, side by side in
  landscape. The touch screen receives fingers placed outside the controls.
- GameCube: Dolphin libretro, with its bundled `Sys` folder (`dolphin-sys.zip`, extracted on first
  launch). Saves follow the contract's `gci_zip` format.
- Dreamcast: Flycast is bundled and supported by the native server contract. Without a BIOS,
  Flycast boots with its HLE BIOS.
- **Cores pinned by `cores.lock`** (SHA-256 of each `.so`). The buildbot only keeps the "latest"
  nightlies: verified files are kept in a content-addressed cache
  (`~/.cache/retrohub-android/cores`). A changed nightly is refused until `--update` is run, then
  tested and the lock committed.
- Modern is the default visual experience. It preserves sharp pixels for most 2D cores,
  applies conservative CUT2 filtering on Game Boy and Game Boy Color, and uses bilinear output for 3D.
  Internal resolution increases within each core's device budget. PlayStation and PS2 default to
  native rendering to avoid enhancement-related graphical glitches.

### Vulkan frontend

- LibretroDroid 0.14.0 only creates OpenGL ES contexts. On a Galaxy S25 (Adreno 830, Android 17) the
  Dolphin core drew a black screen with sound through it, while RetroArch showed the same game and the
  same core revision with its Vulkan driver (and crashed with its own OpenGL one): the fault is the
  phone's OpenGL driver, not the integration. The app therefore ships its own Vulkan libretro frontend.
- `app/src/main/cpp/vk_host.cpp` (library `retrohub_vk`) loads a core, answers the libretro
  environment, creates the Vulkan instance and device the core asks for (negotiation interface v2,
  adding `VK_KHR_swapchain`), and presents the picture the core announces with `set_image`: it is
  blitted, letterboxed by aspect ratio, into a swapchain of a `SurfaceView`. Audio goes through AAudio
  with a lock-free ring buffer; the audio clock paces the game, with a timer fallback and no pacing in
  fast-forward. `VulkanEngine` implements `EmulatorEngine` on top of it, so the game screen, saves,
  states and cheats do not depend on the renderer. `LibretroEngine` stays the OpenGL path.
- Touch is a libretro pointer: the finger position is mapped over the letterboxed picture.
- Some cores send a frame with a null `video_cb` after `set_image` (PS2); both forms present the image.
- Cores that support Vulkan are listed in `CoreOptions.supportsVulkan`, and each one was run on a phone
  before it was added: dolphin, armsx2, azahar and ppsspp. SwanStation and Flycast contain Vulkan code
  but are not enabled, because they were not run. `CoreOptions.vulkanOptions` holds the option each
  core needs to draw with Vulkan.
- "Graphics API" (Auto, OpenGL, Vulkan) is a per-core advanced video setting. **Auto uses Vulkan for
  every core that supports it** (it is the faster API on recent Adreno GPUs, and Dolphin's OpenGL output
  can be black there) and OpenGL otherwise. A silent black screen cannot be detected, so OpenGL stays
  one choice away.
- **Automatic fallback.** `VulkanHealth` writes a marker file before each Vulkan start and removes it on
  the first frame. A marker still there at the next launch (the process died, e.g. a driver crash) or an
  engine failure before the first frame makes Auto use OpenGL for that core, and a failure while Auto is
  in charge restarts the game on OpenGL. Markers are tied to the app version, so an update tries Vulkan
  again. An explicit "Vulkan" choice is never overridden.
- Requires Vulkan 1.1; `NativeVulkan.supported()` checks the loader and the instance. Other phones were
  not tested: only the Adreno 830 was.

### Performance levels

- Each console has three levels (`PerformanceTier`: low, medium, high) that set its internal resolution and the few
  core options that cost time. The level starts from the device class and the profile: Battery or a modest phone is
  always low; a powerful phone is medium, and high in Quality; a mid-range phone is medium, except for the heavy
  emulators (GameCube, 3DS, PS2), which start one level lower unless the profile is Quality.
- Only options whose names and values were read from the core's own list on a phone are set per level
  (Dolphin anisotropy and anti-aliasing, PPSSPP anisotropy, Flycast anisotropy). The debug build prints every option
  with its valid values (`RetroHubVk` tag) and reads `core-options-override.txt` from the app's files to compare
  settings on a phone without rebuilding; release builds ignore that file.
- **The level learns.** On the Vulkan frontend the game's figures are sampled every 5 s (the first 30 s are
  ignored: loading and shader compilation). When the game closes, `PerformanceAdvisor` compares them to the frame
  time. A session of at least a minute where the core's p95 was above 85 % of the frame in 40 % of the samples, or
  with more than six audio gaps per minute, lowers that console's level by one (down to two below its base). A session
  with a p95 under 35 % of the frame everywhere brings a lowered level back. Paused games and fast-forward are not
  sampled. The step is kept per console and core in `AppSettings.performanceSteps`. The player's own resolution
  always wins. The OpenGL path has no timing, so it does not learn.
- Measured on a Galaxy S25 Ultra (Dolphin, Wind Waker, Vulkan): the core takes about 8 ms of the 20 ms a frame has at
  2x, about 10 ms at 3x and 4x; 10x ends above the frame and the phone heats up.

### Audio of the Vulkan frontend

- The sound goes through `AudioRing` (`audio_ring.h`), a lock-free ring between the emulation thread and
  the AAudio callback. When the ring runs dry (a slow frame, a shader compile) the last sample fades out
  over 1 ms instead of dropping to zero, which is an audible click, and the output stays silent until
  25 ms of sound are queued again, then fades in. Without that wait a core that runs slightly too slowly
  produced many tiny gaps, the "crackle". It is tested on the host (`scripts/test.sh native`): the test
  feeds a sine, starves it, and fails on any jump a sine cannot make.
- A swapchain whose present answers "suboptimal" is kept: the picture is shown and only the compositor rotates it.
  Rebuilding it waited for the queue on every frame (the report's `swapchains` and `suboptimal` counters show it).
- The instance asks for Vulkan 1.1 at least, even when the core asks for 1.0 (PPSSPP): with a 1.0 instance the loader
  gives null for the 1.1 functions, and the core crashed calling them. PPSSPP also gets its graphics context
  destroyed before its content, because it frees the context when the content unloads.
- It counts underruns, silent time, dropped frames and the lowest queue level, and `runFrame` records how long
  the core takes per frame and how regularly frames come. They end up in the bug reports.

## Bug reports

- The server's diagnostic is strict (`renderer`, `outcome`, `last_stage` are enums, labels are 160 characters
  of a fixed alphabet) and the free text is 16 000 characters, so everything else goes in the **journal**.
  `composeReportLog` builds it in three parts with their own room, so that the noisy one never pushes out the
  others: the **environment** (app, phone, display, audio outputs, game, settings, core options, GPU), the last
  sixteen **performance lines** (one every ten seconds: frame rate, frame pacing and audio underruns from the
  Vulkan frontend, heat, battery, memory), and the **journal** (core and system messages, each stamped with the
  time since the game started). No game title, name, path, address or account.
- A manual report made while a game runs sends the neutral outcome (`graceful_quit`) once the game has rendered:
  `startup_failure` was wrong for a game that was working, and the server has no "running" value (see
  `docs/server-requests.md`). The journal says the game was running. `renderer` is the engine in charge
  (`vulkan` or `opengles`), `gpu` the device's own name.
- The Vulkan frontend logs under `RetroHubVk` and the cores it runs under `RetroCore`: the report's logcat
  filter lists them, as it does the audio client's warnings. Before, a Vulkan game's report had no native line.

## Local home collections

- Manual folders, their membership, favorites and ordered home pins are device preferences. They
  work offline and do not change server game favorites. They are cleared when switching accounts.
- Recent Home activity combines the server's last-played time, verified download completion and
  the first rendered frame of a local session. Offline sessions therefore remain recent before
  their eventual upload.

## Sync and data

- The **upload queue** is the set of slots modified locally: a local copy whose SHA-256 differs
  from the base revision's. There is no separate table: the state is always true, even after a
  hard stop.
- Autosave like the web: SRAM and state 0 every 60 s (adjustable), on pause and on exit; slots 1
  to 9 at the player's choice. At launch, the most recent compatible state is reloaded, which can
  be turned off in the settings.
- An empty or zero-filled SRAM (game without battery) is not uploaded.
- Server restore (different save_epoch):
  - a locally modified copy becomes a conflict;
  - an unchanged copy takes the restored version;
  - if the server no longer has the slot, the copy restarts from revision 0 and is uploaded again,
    so nothing is lost.
- Another account signing in replaces the local library. Saves stay on disk, tied to their
  `play_game_id`.
- Downloads run as a foreground WorkManager job (progress notification), so they continue with the
  app closed. An interruption leaves a `.part` file resumed with Range on the next download.
- Mobile data is refused for games until the setting is enabled; saves always go through.
- Nothing is backed up by Android (cloud or transfer): the token is tied to the device and progress
  is already on the server.

## Signing and distribution

- **Published like Inkora**: the private source lives on Forgejo; an `YYYY.W.N` tag starts the CI,
  which checks, signs the APK with the distribution key (Forgejo variables), publishes an audited
  snapshot of the code on GitHub (without private history or internal files) and the release with
  the APK and its SHA-256 sums.
- Code under the MIT license, like Inkora; because of LibretroDroid, the APK follows the GPL-3.0.
- `versionCode = year × 1,000,000 + week × 10,000 + number`; `0.1.0` (code 1) between published
  versions.
- **The GitHub build updates itself** (same system as Inkora and Arche), and only that one: the
  release job builds with `RETROHUB_GITHUB_UPDATES=true`, which sets `BuildConfig.GITHUB_UPDATES` and
  merges `app/src/githubUpdates/AndroidManifest.xml` (the `REQUEST_INSTALL_PACKAGES` permission and
  `UpdateFileProvider`) into the release variant, and refuses to run without the distribution key.
  Any other build (debug, local release, a future store build) has neither the permission nor the
  feature. `updates/GithubUpdater` reads the latest GitHub release (anonymous, `User-Agent: RetroHub`,
  separate from the API client so the device token never goes there), accepts only a final release
  whose assets sit under the repository's own `releases/download/<tag>/`, downloads
  `retrohub_<versionCode>.apk` and checks its SHA-256 against the digest GitHub reports or
  `SHA256SUMS`; a mismatch deletes the file. `AppUpdateInstaller` only accepts an `.apk` of the app's
  own package in `cache/updates`, and Android checks the signing key. The launch check and the
  once-per-version offer (`updateCheckAtLaunch`, `updatePromptedVersion`) live in the device settings.
  The server's `apps.android` notice stays; in the GitHub build its button is replaced by the in-app
  install. Rejected: a background updater (Android requires the player's confirmation) and detecting
  the installer at runtime (the permission would stay in every build).
- `-Pretrohub.abis=arm64-v8a` produces a lighter APK for phones; both ABIs are bundled by default.

## Performance and regression checks

- Snapshot serialization waits on the emulation thread from an I/O coroutine. Save comparison uses
  the recorded digest, hashes new snapshots in bounded chunks, and never reads the old snapshot
  into a second full-sized array. The activity waits for its final save before destroying the core.
- Catalogue JSON is decoded before joining local downloads. Search and sorting run on a background
  dispatcher; screen state is retained per route, including library focus and scroll position.
- Download progress is published at most five times per second, plus completion. WorkManager retries
  transient failures, respects the mobile-data setting, and coalesces pending sync requests.
- Release builds enable R8 and resource shrinking. The `benchmark` variant uses the same optimizers,
  debug signing and local test-server access; local CI runs instrumented and end-to-end checks on
  both variants. Test references generate scoped keep rules for the benchmark app, preserving the
  APIs reached from the separate instrumentation APK and their package boundaries. Production builds
  only keep JNI entry points.
  This is a functional regression check, not a hardware performance benchmark.
- Home derives one indexed library model on `Dispatchers.Default`, invalidated only by library
  data and ordering/filter preferences. Rendering, category changes and confirmation share that
  model; per-game progress does not invalidate the entire home. Initial model loading retains a
  requested game or category instead of replacing it with the empty placeholder selection.
- Logical selection and focus do not wait for presentation animations. Render layers interpolate
  item positions and sizes around the fixed cross. The navigation plane resolves
  confirmation against the latest selection, including several commands delivered in the same frame.
  Longer touch drags advance continuously, and directional repeat accelerates while remaining
  interruptible. Background movement briefly yields to navigation without resetting its phase.
- `scripts/test.sh performance` restores normal Android animation scales for a real-clock optimized
  instrumentation run and restores the previous scales on exit. It checks rapid Down+A (including a
  100 ms gap), large-library loading and coarse emulator latency/sort budgets. Results and screenshots
  are kept under `build/performance/benchmark/`. These diagnose regressions; GPU timing, power use and
  refresh-rate targets still require representative physical devices.


- Landscape home composes only a bounded window of covers around the
  selected game. A pure `HomeLayout` fits the category row, the cover row and the right-hand panel
  to the viewport. The selected ID remains authoritative during every transition; outgoing columns
  have neither interactive targets nor accessible labels.
- The cross geometry uses the actual home viewport after header, hints and safe insets, rather
  than physical display dimensions. Covers, category spacing and neighbor pitch scale with it;
  bounded sizes preserve touch targets on small windows and keep tablet covers restrained.
  Preview width is limited by both available height and the title's text scale. It yields to text
  below a useful size, and its reserved lane prevents artwork from overlapping the title.
  Edge fading only changes individual icon opacity, without a full-screen offscreen mask.
- Category translation, cover scale and row position are read in render layers. Selection halos use
  cached brushes, and background sheets use cached alpha masks. Small cover-only blur is limited to
  movement and disabled with reduced motion. No screen-sized live blur or continuous particle loop
  is needed. This follows Compose's [deferred state reads](https://developer.android.com/develop/ui/compose/performance/bestpractices)
  and [graphics modifier guidance](https://developer.android.com/develop/ui/compose/graphics/draw/modifiers).
- Landscape actions and tools share a modal side-panel boundary. Nested tools retain their parent
  canvas, transition in navigation-stack order, and preserve saved page state. Dismissal is guarded
  against repeated input while the closing transition finishes. Portrait keeps its existing layout.
- Selected-game details and artwork appear after 420 ms without another selection. An ID-keyed,
  cancellable effect prevents stale previews, while artwork always comes from the current library
  record. The existing native contract supplies screenshots and covers; those are resolved through
  the authenticated artwork client and its offline cache, with the usual silent local fallback.
  No video endpoint or upstream metadata URL is assumed.


## Save-conflict notification entry

- Conflict notifications use their own immutable pending intent and an explicit review action.
  Download notifications have separate request identities. The main activity consumes the action
  once on creation or new-intent delivery; it suppresses automatic last-game launch and reuses the
  existing choice prompt after account/setup loading.
- The same comparison screen serves a single game's launch check or all pending games from the
  summary notification. Save-store observation combines Room and account-scoped native saves, so
  resolving one conflict reveals the next. Neither opening nor dismissing the prompt writes a save.
  An already resolved notification shows the current up-to-date state.
- Version cards use the actual pane width and text scale to choose columns or a vertical stack,
  rather than relying on physical screen orientation inside a narrower landscape side panel.
- Active XMB category labels can extend beneath neighboring icons and wrap to two lines. Selected
  titles and actions also have two lines, with height reserved in the cross geometry. Games without
  artwork give the remaining width back to text, keeping the compact large-text view readable.

## Automatic save without stutter

**No periodic save.** Even after the work below, ARMSX2 spends about 190 ms in its own
`retro_serialize` (68 MiB state, Galaxy S25 Ultra), a visible stutter every minute that no app-side
change can remove. The timer and the "Sauvegarde automatique" interval setting are gone; the
`auto_save_seconds` account preference is no longer read nor written (the web's value is left
untouched). The state (slot 0) and the in-game save are written when the player leaves the game:
`GameActivity.onPause` (Home, another app, screen lock, call, recents) and `finish()` (quit).
After a crash or a kill while the game is in the foreground, the progress since the last
pause or exit is lost. The sync is queued once after the pause save, only if a save changed (`saveInBackground` compares the stored digests before and after), and when the game ends; WorkManager already merges pending requests, and nothing loops.

An automatic save used to hold the game still for the whole operation on PS2, 3DS and PSP: it paused
the engine (frames and sound), then captured the state, hashed and wrote it, copied, zipped and
hashed the native cards or title data, and only then resumed. On PPSSPP with an 80 MiB state that
was 560 to 670 ms; on the other consoles the capture alone still blocked the emulation thread.

- **The game only waits for the capture.** `GameSession.autoSave` takes the session lock for the
  capture alone: the state, plus a listing of the native files made just before it. Hashing, the
  atomic write, the copy and ZIP of the native files, `recordLocal` and the sync queue run on the I/O
  dispatcher while the game runs. There is no engine pause any more, so no audio cut either.
- **Capture into reused native memory.** LibretroDroid's `serializeState` allocates a cold native
  buffer of the state size, serializes into it, then allocates and fills a Java array of the same
  size, all on the emulation thread. `NativeState` (the app's own JNI library, which already
  reaches the loaded core through `dlopen(RTLD_NOLOAD)` for rotation) calls `retro_serialize_size`
  and `retro_serialize` on that same thread into a buffer that stays allocated between saves. The
  snapshot (`StateSnapshot`) is streamed to the hash and the file, then its buffer returns to the
  pool; one buffer stays warm, extra ones are freed. Any failure falls back to LibretroDroid's call.
  Restores still use LibretroDroid, which reads the same bytes.
- **Native files: a copy proven consistent, taken only when needed.** The files are listed before
  the capture (name, size, modification time). If that fingerprint equals the last archive's, and
  the newest file is older than 100 ms (or the game is paused), nothing is copied. Otherwise the
  files are copied to a staging folder and listed again: equal fingerprints mean the copy is the
  state of the files at the capture, whatever the game did in between. A running game whose files
  move during the copy keeps the previous archive and tries again at the next save (it writes a card
  rarely); a paused game (pause menu, backgrounding, exit) lists and copies again up to three times.
- **Order and failure.** Captures are numbered under the lock; writes take a second lock in that
  order, and one that finds a newer number already stored is dropped. A write goes to a `.tmp`
  file and is moved into place together with its record in a non-cancellable block, so a failed or
  cancelled save leaves the previous file and record. The exit save runs after cancelling the timer
  loop and waits for the write in progress; loading slot 0 also waits for it.
- **What is not changed.** The 60 s default frequency is kept: the capture on the emulation thread is
  cheap enough now. A phone where the core's own `retro_serialize` is the bottleneck would still
  gain from capturing less often or on pause, which would widen the window lost after a crash.

## Safe DS restart and Android pause ownership

An emulator regression with a generated DS cartridge reproduced a native segmentation fault inside
`retro_reset`, after backgrounding and resuming. Legacy melonDS caches the pointer to
`retro_game_info`, while LibretroDroid 0.14.0 supplies that structure on its loading function's stack.
The reset callback later reloads the cartridge from invalid metadata. The app avoids that callback
for melonDS: it captures the initial machine state before restoring the player's snapshot, then
restarts from that checkpoint while retaining the current battery save. A failed restore rolls back
to the previous state. The checkpoint is transient, stays local and is never synced.

The view's lifecycle owns EGL and native pause/resume. Opening the pause menu only stops continuous
rendering and mutes audio, instead of invoking the view and native lifecycle a second time. Native
snapshot, restore and reset commands suspend callers on the emulation queue; viewport updates do
not wait for that queue on Android's main thread. Session resets share the snapshot lock.

References: [legacy melonDS reset](https://github.com/libretro/melonDS/blob/master/src/libretro/libretro.cpp),
[LibretroDroid 0.14.0 game loading](https://github.com/Swordfish90/LibretroDroid/blob/0.14.0/libretrodroid/src/main/cpp/libretrodroid.cpp).
