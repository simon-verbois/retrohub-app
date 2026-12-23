package ovh.verbois.retrohub.mods

import okio.Buffer
import ovh.verbois.retrohub.api.ModRelease
import ovh.verbois.retrohub.api.ModSelection
import ovh.verbois.retrohub.core.sha256
import ovh.verbois.retrohub.game.Cheat

/**
 * [layered]: the server keeps the order of the mods, so texture and RomFS files may be brought by several of them.
 * [programs]: it also accepts several mods with program files, the last one giving the whole program.
 */
data class ModEnvironment(
    val console: String,
    val core: String,
    val build: String?,
    val titleId: String?,
    val romSha: String,
    val layered: Boolean = true,
    val programs: Boolean = true,
)

/** What the order of a mod does to the files of the others: files it replaces, and files replaced by a later mod. */
data class ModLayering(val replaces: Int, val replaced: Int)

/** [winner] (later in the load order) brings [files] files that [loser] also brings, with other content. */
data class ModOverride(val winner: String, val loser: String, val files: Int)

/** Normalized destinations are owned by installers, never supplied by the server. */
data class ModPlan(
    /** In load order: when several mods bring the same file, the last one wins. */
    val releases: List<ModRelease>,
    val fingerprint: String?,
    val gameplayFingerprint: String?,
    val files: List<ModPlannedFile>,
    val cheats: List<Cheat>,
    val titleId: String?,
)
data class ModPlannedFile(val artifact: String, val source: String, val destination: String)

object ModPlanner {
    const val TEXTURES = "azahar_textures_v1"
    const val ROMFS = "azahar_romfs_v1"
    const val EXEFS = "azahar_exefs_v1"
    const val CHEATS = "azahar_cheats_v1"
    private const val PROGRAM_KEY = "program"
    private val PROGRAM_CODE = setOf("code.ips", "code.bin", "code.bps")
    private val PROGRAM_FILES = PROGRAM_CODE + "exheader.bin"
    val installers = setOf(TEXTURES, ROMFS, EXEFS, CHEATS)
    const val MAX_OBJECT = 8L * 1024 * 1024 * 1024
    const val MAX_EXPANDED = 16L * 1024 * 1024 * 1024
    const val MAX_FILES = 100_000

    /** Why [release] cannot be used on this device, or null when it can. */
    fun compatibility(release: ModRelease, environment: ModEnvironment): ModProblem? = try {
        validate(release, environment)
        null
    } catch (error: ModProblem) {
        error
    }

    fun plan(selections: List<ModSelection>, available: List<ModRelease>, environment: ModEnvironment): ModPlan {
        check(selections.size <= 64 && selections.distinctBy { it.id }.size == selections.size, ModReason.ONE_VERSION_PER_MOD)
        val chosen = selections.map { selection ->
            available.singleOrNull { it.selection == selection } ?: throw ModProblem(ModReason.MISSING_RELEASE)
        }
        chosen.forEach { validate(it, environment) }
        for (release in chosen) check(chosen.none { it.selection.id in release.conflicts }, ModReason.CONFLICT)
        val load = traverse(chosen, chosen)
        val title = environment.titleId.orEmpty().uppercase()
        // Each file keeps the release that brings it, so a clash can name the mods in conflict.
        val owned = load.flatMap { release ->
            release.components.flatMap { component ->
                val prefix = when (component.installer) {
                    TEXTURES -> "textures/$title/"
                    ROMFS -> "mods/$title/romfs/"
                    EXEFS -> "mods/$title/exefs/"
                    else -> ""
                }
                component.artifact?.let { artifact ->
                    artifact.files.map {
                        // Azahar reads the extended header beside exefs/, not inside it.
                        val destination = if (component.installer == EXEFS && it.path == "exheader.bin") "mods/$title/exheader.bin" else prefix + it.path
                        release to ModPlannedFile(artifact.sha256.lowercase(), it.path, destination)
                    }
                }
                    ?: emptyList()
            }
        }
        check(owned.size <= MAX_FILES, ModReason.TOO_BIG)
        val byDestination = owned.groupBy({ it.second.destination.lowercase() }, { it.first })
        // The program (code and header) is layered as a whole: only the last mod that brings one gives it. Other ExeFS files are not shared.
        val program = "mods/$title/exefs/".lowercase()
        val header = "mods/$title/exheader.bin".lowercase()
        fun isProgram(destination: String) = destination.lowercase().let { it == header || it.removePrefix(program) in PROGRAM_CODE }
        byDestination.filterKeys { it.startsWith(program) && !isProgram(it) }.values
            .firstOrNull { it.distinct().size > 1 }?.let { clash(it, ModReason.SAME_FILE) }
        // Texture and RomFS files may come from several mods when the server keeps the order: the last one wins.
        if (!environment.layered) byDestination.values.firstOrNull { it.distinct().size > 1 }?.let { clash(it, ModReason.SAME_FILE) }
        // A file standing where another mod has a folder.
        for ((file, releases) in byDestination) {
            var parent = file.substringBeforeLast('/', "")
            while (parent.isNotEmpty()) {
                byDestination[parent]?.let { clash((releases + it).distinct(), ModReason.SAME_FOLDER) }
                parent = parent.substringBeforeLast('/', "")
            }
        }
        // The core has aliases for the code files: one mod brings a single one.
        for (release in load) {
            if (owned.count { it.first == release && it.second.destination.lowercase().removePrefix(program) in PROGRAM_CODE } >
                1
            ) {
                clash(listOf(release), ModReason.SAME_PROGRAM)
            }
        }
        val programmers = load.filter { programOf(it).isNotEmpty() }
        if (!environment.programs && programmers.size > 1) clash(programmers, ModReason.SAME_PROGRAM)
        val winner = programmers.lastOrNull()
        check(
            load.flatMap { it.components }.mapNotNull { it.artifact }.distinctBy { it.sha256 }.sumOf { it.files.sumOf { f -> f.size } } <= MAX_EXPANDED,
            ModReason.TOO_BIG,
        )
        // One file per destination: the last mod of the load order.
        val files = owned.filter { !isProgram(it.second.destination) || it.first == winner }
            .groupBy { it.second.destination.lowercase() }.values.map { it.last().second }
        return ModPlan(
            load,
            fingerprint(load, false),
            fingerprint(load, true),
            files,
            canonical(load).flatMap {
                it.components
            }.flatMap { it.cheats },
            environment.titleId?.takeIf { Regex("00040000[0-9a-fA-F]{8}").matches(it) },
        )
    }

    /** [roots] and what they require, dependencies first; the roots keep their order. */
    private fun traverse(roots: List<ModRelease>, chosen: List<ModRelease>): List<ModRelease> {
        val ordered = mutableListOf<ModRelease>()
        val visiting = mutableSetOf<ModSelection>()
        fun visit(release: ModRelease) {
            if (release in ordered) return
            check(visiting.add(release.selection), ModReason.CIRCULAR)
            for (required in release.requires) {
                val dependency = chosen.singleOrNull { it.selection == required }
                    ?: throw ModProblem(ModReason.REQUIRES_MISSING, release.name)
                visit(dependency)
            }
            visiting.remove(release.selection)
            ordered += release
        }
        roots.forEach(::visit)
        return ordered
    }

    /** The order the fingerprints are computed in, the same as the server's: roots by increasing identifier. */
    private fun canonical(load: List<ModRelease>): List<ModRelease> = traverse(load.sortedBy { it.selection.id }, load)

    /**
     * The mods, in load order, whose priority changes the installed files: those that bring a file with the same path
     * and a different content to another selected mod. The gameplay view leaves the textures out.
     */
    fun competing(load: List<ModRelease>, gameplayOnly: Boolean): List<ModRelease> {
        val involved = contenders(load, gameplayOnly).values.filter { it.values.toSet().size > 1 }.flatMap { it.keys }.toSet()
        return load.filter { it.selection.id in involved }
    }

    /** A mod's program: its code and header files with their SHA-256, which go together. */
    private fun programOf(release: ModRelease): List<Pair<String, String>> = release.components.filter { it.installer == EXEFS }
        .flatMap { c -> c.artifact?.files.orEmpty().filter { it.path.lowercase() in PROGRAM_FILES }.map { it.path.lowercase() to it.sha256.lowercase() } }
        .sortedBy { it.first }

    /** For each mod of [load] that takes part in a file contest, how many files it replaces and how many replace it. */
    fun layering(load: List<ModRelease>): Map<String, ModLayering> {
        val all = overrides(load)
        val replaces = all.groupBy { it.winner }.mapValues { (_, list) -> list.sumOf { it.files } }
        val replaced = all.groupBy { it.loser }.mapValues { (_, list) -> list.sumOf { it.files } }
        return (replaces.keys + replaced.keys).associateWith { ModLayering(replaces[it] ?: 0, replaced[it] ?: 0) }
    }

    /** Who wins over whom in [load]: for each pair of mods, how many files the later one takes from the earlier one. */
    fun overrides(load: List<ModRelease>): List<ModOverride> {
        val counts = linkedMapOf<Pair<String, String>, Int>()
        for ((key, contest) in contenders(load, false)) {
            if (contest.values.toSet().size < 2) continue
            val winner = load.last { it.selection.id in contest }.selection.id
            for ((id, content) in contest) {
                if (id == winner || content == contest.getValue(winner)) continue
                // The program counts for all its files.
                val files = if (key == PROGRAM_KEY) programOf(load.first { it.selection.id == id }).size else 1
                counts.merge(winner to id, files, Int::plus)
            }
        }
        return counts.map { (pair, files) -> ModOverride(pair.first, pair.second, files) }
    }

    /** For every texture/RomFS/ExeFS path: the content (SHA-256) each mod brings, by mod identifier. */
    private fun contenders(load: List<ModRelease>, gameplayOnly: Boolean): Map<String, Map<String, String>> {
        val owners = mutableMapOf<String, MutableMap<String, String>>()
        for (release in load) {
            for (component in release.components) {
                if (component.installer == CHEATS || (gameplayOnly && component.installer == TEXTURES)) continue
                for (file in component.artifact?.files.orEmpty()) {
                    // The program competes as a whole, below.
                    if (component.installer == EXEFS && file.path.lowercase() in PROGRAM_FILES) continue
                    owners.getOrPut("${component.installer}/${file.path}".lowercase()) { mutableMapOf() }[release.selection.id] = file.sha256.lowercase()
                }
            }
        }
        for (release in load) {
            val program = programOf(release)
            if (program.isNotEmpty()) {
                owners.getOrPut(PROGRAM_KEY) { mutableMapOf() }[release.selection.id] =
                    program.joinToString(";") { "${it.first}:${it.second}" }
            }
        }
        return owners
    }

    private fun validate(release: ModRelease, environment: ModEnvironment) {
        check(hash(environment.romSha), ModReason.GAME_NEEDED)
        check(
            environment.console == "3ds" && environment.core == "azahar" && release.console == environment.console && release.core == environment.core,
            ModReason.EMULATOR_UNSUPPORTED,
        )
        check(
            environment.titleId != null && Regex("00040000[0-9a-fA-F]{8}").matches(environment.titleId) &&
                release.titleIds.any { it.equals(environment.titleId, true) },
            ModReason.EDITION_MISMATCH,
        )
        check(release.coreBuilds.isEmpty() || environment.build in release.coreBuilds, ModReason.UPDATE_APP)
        check(release.romSha256.isEmpty() || release.romSha256.any { it.equals(environment.romSha, true) }, ModReason.OTHER_GAME_VERSION)
        check(
            listOf(release.selection.id, release.selection.version, release.selection.variant).all {
                Regex("[A-Za-z0-9_.:+-]{1,200}").matches(it)
            },
            ModReason.INVALID_DESCRIPTION,
        )
        check(release.components.isNotEmpty() && release.components.size <= 16, ModReason.INCOMPLETE)
        val gameplay = release.components.any { it.installer != TEXTURES }
        check(!gameplay || release.romSha256.isNotEmpty(), ModReason.COMPATIBILITY_UNKNOWN)
        for (component in release.components) {
            check(component.installer in installers, ModReason.TYPE_UNSUPPORTED)
            if (component.installer == CHEATS) {
                check(
                    component.artifact == null && component.cheats.isNotEmpty() && component.cheats.size <= 256 &&
                        component.cheats.all {
                            it.code.length in 1..16_384 && it.name.length <= 200 &&
                                it.name.none { c -> c == '[' || c == ']' || c.code < 32 } &&
                                it.code.lines().all { line -> Regex("[0-9a-fA-F]{8} [0-9a-fA-F]{8}").matches(line) }
                        },
                    ModReason.INVALID_CODES,
                )
            } else {
                check(component.cheats.isEmpty(), ModReason.INVALID_DESCRIPTION)
                val artifact = component.artifact ?: throw ModProblem(ModReason.FILES_MISSING)
                check(hash(artifact.sha256) && artifact.size in 1..MAX_OBJECT && artifact.files.size in 1..MAX_FILES, ModReason.INVALID_FILES)
                check(artifact.url == "/api/v1/native/mods/objects/${artifact.sha256.lowercase()}", ModReason.BAD_ADDRESS)
                check(artifact.files.none { it.path.substringBefore('/') == ".complete" }, ModReason.INVALID_FILES)
                check(
                    artifact.files.all { safePath(it.path) && hash(it.sha256) && it.size in 0..MAX_EXPANDED } &&
                        artifact.files.sumOf { it.size } in 1..MAX_EXPANDED &&
                        artifact.files.distinctBy { it.path.lowercase() }.size == artifact.files.size,
                    ModReason.INVALID_FILES,
                )
                if (component.installer ==
                    TEXTURES
                ) {
                    check(
                        artifact.files.all {
                            it.path.substringAfterLast('.').lowercase() in setOf("png", "dds", "ktx", "json")
                        },
                        ModReason.UNSUPPORTED_TEXTURES,
                    )
                }
                if (component.installer ==
                    EXEFS
                ) {
                    check(
                        artifact.files.all {
                            it.path in setOf("code.ips", "code.bps", "code.bin", "exheader.bin", "icon.bin", "banner.bin", "logo.bin")
                        },
                        ModReason.UNSUPPORTED_PATCH,
                    )
                }
            }
        }
    }

    /**
     * Length-prefixed UTF-8 records; the server implements this same versioned algorithm. [load] is in load order:
     * the mods are hashed in the canonical order, and the load order only enters it, as a trailing record, for the
     * mods that compete for a file.
     */
    fun fingerprint(load: List<ModRelease>, gameplayOnly: Boolean): String? {
        val selected = canonical(load).map { it to it.components.filter { c -> !gameplayOnly || c.installer != TEXTURES } }.filter { it.second.isNotEmpty() }
        if (selected.isEmpty()) return null
        val data = Buffer()
        fun add(value: String) {
            val bytes = value.encodeToByteArray()
            data.writeInt(bytes.size)
            data.write(bytes)
        }
        add(if (gameplayOnly) "retrohub-gameplay-v1" else "retrohub-mods-v1")
        add(selected.size.toString())
        for ((release, components) in selected) {
            add(release.selection.id)
            add(release.selection.version)
            if (!gameplayOnly) add(release.selection.variant)
            add(components.size.toString())
            for (component in components) {
                add(component.installer)
                add(component.artifact?.sha256?.lowercase().orEmpty())
                add(component.cheats.size.toString())
                component.cheats.forEach {
                    add(it.code)
                    add(it.enabled.toString())
                }
            }
        }
        val priority = competing(load, gameplayOnly)
        if (priority.isNotEmpty()) {
            add("priority")
            add(priority.size.toString())
            priority.forEach { add(it.selection.id) }
        }
        return sha256(data.readByteArray())
    }

    fun hash(value: String) = Regex("[a-fA-F0-9]{64}").matches(value)
    fun safePath(value: String) = value.length in 1..512 && !value.startsWith('/') && value.none { it == '\\' || it == ':' || it.code < 32 } &&
        value.split('/').all { it.isNotEmpty() && it != "." && it != ".." }

    /** Names the mods in conflict (`A + B`) in the explanation. */
    private fun clash(releases: List<ModRelease>, reason: ModReason): Nothing = throw ModProblem(reason, releases.distinct().joinToString(" + ") { it.name })

    private fun check(condition: Boolean, reason: ModReason) {
        if (!condition) throw ModProblem(reason)
    }
}
