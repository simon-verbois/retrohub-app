package ovh.verbois.retrohub.sync

import okio.FileSystem
import okio.Path

/** Extracts the [zip] archive into [destination]; refuses paths that would escape the folder. */
expect fun unzip(fs: FileSystem, zip: Path, destination: Path)

/** Writes a flat ZIP containing [files] (GameCube GCI saves). */
expect fun zipFlat(fs: FileSystem, files: List<Path>, destination: Path)

/** File names of an archive, without extracting it. */
expect fun zipEntries(fs: FileSystem, zip: Path): List<String>

internal fun safeEntryName(name: String): String? {
    val normalized = name.replace('\\', '/').trimStart('/')
    if (normalized.isEmpty() || normalized.endsWith("/")) return null
    if (normalized.split('/').any { it == ".." }) return null
    return normalized
}

/** Write a deterministic archive with explicit relative paths. */
expect fun zipFiles(fs: FileSystem, files: Map<String, Path>, destination: Path)
