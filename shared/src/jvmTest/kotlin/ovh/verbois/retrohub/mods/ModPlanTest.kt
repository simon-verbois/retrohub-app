package ovh.verbois.retrohub.mods

import ovh.verbois.retrohub.api.*
import ovh.verbois.retrohub.core.sha256
import ovh.verbois.retrohub.game.Cheat
import kotlin.test.*

class ModPlanTest {
    @Test
    fun largeTextureManifestsAreSharedAcrossCatalogueInstalledCopiesAndHistory() {
        val release = modRelease(files = (1..1000).map { ModFile("texture-$it.png", 3, "b".repeat(64)) })
        val installation = ModInstallation(ModProfile(1, listOf(release.selection)), listOf(release))
        val state = ModLocalState(
            catalogue = ModCatalogue(gameId = "game", releases = listOf(release)),
            active = installation,
            installed = listOf(release),
            history = (1..20).map { installation.copy(profile = installation.profile.copy(revision = it)) },
        )
        val encoded = ApiJson.encodeToString(ModLocalState.serializer(), state)
        assertTrue(encoded.length < 2 * ApiJson.encodeToString(ModRelease.serializer(), release).length)
        val restored = ApiJson.decodeFromString(ModLocalState.serializer(), encoded)
        assertEquals(state, restored)
        assertSame(restored.active!!.releases.single(), restored.history.first().releases.single())
        assertSame(restored.catalogue!!.releases.single(), restored.installed.single())
    }

    @Test
    fun fingerprintHasAStableCrossClientContractVector() {
        val release = modRelease("camera").copy(
            selection = ModSelection("camera", "1"),
            romSha256 = listOf(modEnvironment.romSha),
            components = listOf(ModComponent(ModPlanner.CHEATS, cheats = listOf(Cheat("Camera", "12345678 00000001")))),
        )
        val plan = ModPlanner.plan(listOf(release.selection), listOf(release), modEnvironment)
        assertEquals("0c6174b7f240db2ed1e2d468c0638d868302d4d0ca629830484c3cbfccd8176f", plan.fingerprint)
        assertEquals("9ccaf6429016ae7609f8499b2ff2f5fd272b06cb941d672465c0e3a8433e560b", plan.gameplayFingerprint)
    }

    @Test
    fun textureQualityChangesStateIdentityWhileSharingGameProgress() {
        val first = modRelease()
        val other = first.copy(selection = first.selection.copy(variant = "4k"))
        val a = ModPlanner.plan(listOf(first.selection), listOf(first), modEnvironment)
        val b = ModPlanner.plan(listOf(other.selection), listOf(other), modEnvironment)
        assertNull(a.gameplayFingerprint)
        assertNotEquals(a.fingerprint, b.fingerprint)
        assertEquals("textures/0004000000033600/image.png", a.files.single().destination)
    }

    @Test
    fun gameplayIdentityIgnoresVisualAdditionsAndSelectionOrder() {
        val patch = modRelease("camera", ModPlanner.EXEFS, listOf(ModFile("code.bps", 3, "b".repeat(64))))
        val texture = modRelease()
        val only = ModPlanner.plan(listOf(patch.selection), listOf(patch), modEnvironment)
        val combined = ModPlanner.plan(listOf(texture.selection, patch.selection), listOf(texture, patch), modEnvironment)
        val reordered = ModPlanner.plan(listOf(patch.selection, texture.selection), listOf(texture, patch), modEnvironment)
        assertNotNull(only.gameplayFingerprint)
        assertEquals(only.gameplayFingerprint, combined.gameplayFingerprint)
        assertEquals(reordered.fingerprint, combined.fingerprint)
        assertNotEquals(only.fingerprint, combined.fingerprint)
    }

    @Test
    fun conflictsOverlappingFilesAndDependencyCyclesAreRejected() {
        val first = modRelease()
        val second = first.copy(selection = ModSelection("other", "1", "1080p"))
        fun rejected(a: ModRelease, b: ModRelease) {
            assertFailsWith<ModProblem> { ModPlanner.plan(listOf(a.selection, b.selection), listOf(a, b), modEnvironment) }
        }
        // A server that does not keep the order of the mods still refuses two mods bringing the same file.
        assertFailsWith<ModProblem> {
            ModPlanner.plan(listOf(first.selection, second.selection), listOf(first, second), modEnvironment.copy(layered = false))
        }
        rejected(first.copy(conflicts = listOf("other")), second)
        rejected(first.copy(requires = listOf(second.selection)), second.copy(requires = listOf(first.selection)))
        val missing = assertFailsWith<ModProblem> {
            ModPlanner.plan(listOf(first.selection), listOf(first.copy(requires = listOf(second.selection))), modEnvironment)
        }
        // The failure is typed data: the reason and its argument are resolved to text where the screen is drawn.
        assertEquals(ModReason.REQUIRES_MISSING, missing.reason)
        assertEquals(first.name, missing.argument)
        val conflict = assertFailsWith<ModProblem> {
            ModPlanner.plan(listOf(first.selection, second.selection), listOf(first.copy(conflicts = listOf("other")), second), modEnvironment)
        }
        assertEquals(ModReason.CONFLICT, conflict.reason)
    }

    @Test
    fun unknownInstallersWrongGamesBuildsAndUnverifiedGameplayAreRejected() {
        val first = modRelease()
        for (release in listOf(
            first.copy(console = "nds"),
            first.copy(core = "citra"),
            first.copy(titleIds = listOf("0004000000033500")),
            first.copy(coreBuilds = listOf("other")),
            first.copy(romSha256 = listOf("other")),
            first.copy(components = listOf(first.components.single().copy(installer = "external_exe_v1"))),
            first.copy(components = listOf(first.components.single().copy(installer = ModPlanner.ROMFS))),
        )) {
            assertNotNull(ModPlanner.compatibility(release, modEnvironment))
        }
        assertNotNull(ModPlanner.compatibility(first, modEnvironment.copy(titleId = "../../outside")))
    }

    @Test
    fun maliciousPathsAndDownloadOriginsNeverBecomeInstallTargets() {
        val first = modRelease()
        val component = first.components.single()
        val artifact = component.artifact!!
        for (path in listOf("../image.png", "/image.png", "folder/../image.png", "a\\image.png", "a//image.png", "C:image.png", ".complete")) {
            val bad = first.copy(components = listOf(component.copy(artifact = artifact.copy(files = listOf(artifact.files.single().copy(path = path))))))
            assertNotNull(ModPlanner.compatibility(bad, modEnvironment), path)
        }
        assertNotNull(
            ModPlanner.compatibility(
                first.copy(components = listOf(component.copy(artifact = artifact.copy(url = "https://other.invalid/object")))),
                modEnvironment,
            ),
        )
    }

    @Test
    fun executableAliasesCannotAccidentallyStack() {
        val both = modRelease("both", ModPlanner.EXEFS, listOf(ModFile("code.ips", 3, "b".repeat(64)), ModFile("code.bin", 3, "c".repeat(64))))
        assertEquals(ModReason.SAME_PROGRAM, assertFailsWith<ModProblem> { ModPlanner.plan(listOf(both.selection), listOf(both), modEnvironment) }.reason)
    }

    @Test
    fun aClashNamesTheModsInConflict() {
        fun exefs(id: String, vararg files: String) = modRelease(id, ModPlanner.EXEFS, files.map { ModFile(it, 3, "b".repeat(64)) })
        fun problem(environment: ModEnvironment, vararg releases: ModRelease) = assertFailsWith<ModProblem> {
            ModPlanner.plan(releases.map { it.selection }, releases.toList(), environment)
        }
        // A server that does not layer programs keeps refusing them, naming the mods.
        val old = modEnvironment.copy(programs = false)
        val program = problem(old, exefs("single-screen", "code.ips"), exefs("hd", "code.ips", "exheader.bin"), modRelease("trees"))
        assertEquals(ModReason.SAME_PROGRAM, program.reason)
        assertEquals("Mod single-screen + Mod hd", program.argument)
        // Banner, icon and logo are not part of the program.
        val banner = problem(modEnvironment, exefs("one", "banner.bin"), exefs("two", "banner.bin"))
        assertEquals(ModReason.SAME_FILE, banner.reason)
        assertEquals("Mod one + Mod two", banner.argument)
    }

    @Test
    fun extendedHeaderIsInstalledBesideTheExefsFolder() {
        val patch = modRelease(
            "camera",
            ModPlanner.EXEFS,
            listOf(ModFile("code.ips", 3, "b".repeat(64)), ModFile("exheader.bin", 3, "c".repeat(64))),
        )
        assertNull(ModPlanner.compatibility(patch, modEnvironment))
        val plan = ModPlanner.plan(listOf(patch.selection), listOf(patch), modEnvironment)
        assertEquals(
            setOf("mods/0004000000033600/exefs/code.ips", "mods/0004000000033600/exheader.bin"),
            plan.files.map { it.destination }.toSet(),
        )
        val unsupported = modRelease("other", ModPlanner.EXEFS, listOf(ModFile("main.bin", 3, "b".repeat(64))))
        assertNotNull(ModPlanner.compatibility(unsupported, modEnvironment))
    }

    @Test
    fun theLastModThatBringsAProgramGivesAllOfIt() {
        fun program(id: String, vararg files: String) = layered(id, ModPlanner.EXEFS, files.associateWith { id })
        val single = program("single", "code.ips", "exheader.bin")
        val hd = program("hd", "code.ips", "exheader.bin")
        val header = program("header", "exheader.bin")
        fun sources(vararg order: ModRelease) =
            ModPlanner.plan(order.map { it.selection }, order.toList(), modEnvironment).files.map { it.destination to it.artifact }.toSet()
        val title = "mods/0004000000033600"
        assertEquals(setOf("$title/exefs/code.ips", "$title/exheader.bin").map { it to hd.components.single().artifact!!.sha256 }.toSet(), sources(single, hd))
        assertEquals(
            setOf("$title/exefs/code.ips", "$title/exheader.bin").map {
                it to single.components.single().artifact!!.sha256
            }.toSet(),
            sources(hd, single),
        )
        // A header alone, last: it gives the program, the others' code does not stay with it.
        assertEquals(setOf("$title/exheader.bin" to header.components.single().artifact!!.sha256), sources(single, hd, header))
        // The tags count the program's files, and a banner stays outside of it.
        assertEquals(mapOf("hd" to ModLayering(2, 0), "single" to ModLayering(0, 2)), ModPlanner.layering(listOf(single, hd)))
        assertEquals(listOf(ModOverride("hd", "single", 2)), ModPlanner.overrides(listOf(single, hd)))
        // Fingerprints written by the server: the order matters for different programs only.
        fun vectors(vararg order: ModRelease) = listOf(ModPlanner.fingerprint(order.toList(), false), ModPlanner.fingerprint(order.toList(), true))
        assertEquals(
            listOf("c0b00c2220861f95e68b5158aa03428995542d5c6c66dca4f1bd61a7de058e12", "5a01671c768f1ec647d6c80920e1413e77d71f5963f014942ea357a0d1959c3a"),
            vectors(single, hd),
        )
        assertEquals(
            listOf("de33b4ceb20d1ac678ded601072826c7e25913f2e8c45c3dec51b6d2088061ee", "5045121b570510bcc5990bc6678dc7266383e37f8af2fd44a805ffe296df48ae"),
            vectors(hd, single),
        )
        // The same program from two mods needs no order.
        val twin = layered("twin", ModPlanner.EXEFS, mapOf("code.ips" to "single", "exheader.bin" to "single"))
        assertEquals(emptyList(), ModPlanner.competing(listOf(single, twin), false))
    }

    @Test
    fun cheatNamesAndCodeLinesCannotInjectConfiguration() {
        val first = modRelease().copy(
            romSha256 = listOf(modEnvironment.romSha),
            components = listOf(
                ModComponent(
                    ModPlanner.CHEATS,
                    cheats = listOf(Cheat("Caméra", "12345678 00000001")),
                ),
            ),
        )
        assertNull(ModPlanner.compatibility(first, modEnvironment))
        for (cheat in listOf(Cheat("Injected]\n[Other", "12345678 00000001"), Cheat("Code", "*citra_enabled"))) {
            assertNotNull(ModPlanner.compatibility(first.copy(components = listOf(ModComponent(ModPlanner.CHEATS, cheats = listOf(cheat)))), modEnvironment))
        }
    }

    private fun layered(id: String, installer: String, files: Map<String, String>): ModRelease {
        val artifact = sha256(id.encodeToByteArray())
        return ModRelease(
            ModSelection(id, "1", "default"),
            id,
            titleIds = listOf(modEnvironment.titleId!!),
            romSha256 = listOf(modEnvironment.romSha),
            components = listOf(
                ModComponent(
                    installer,
                    ModArtifact(
                        artifact,
                        9,
                        "/api/v1/native/mods/objects/$artifact",
                        files.map { (path, seed) ->
                            ModFile(path, 3, sha256(seed.encodeToByteArray()))
                        },
                    ),
                ),
            ),
        )
    }

    @Test
    fun theLastModOfTheLoadOrderWinsAFileBroughtBySeveralMods() {
        val a = layered("a", ModPlanner.ROMFS, mapOf("actor/link.zar" to "a", "x.bin" to "a"))
        val b = layered("b", ModPlanner.ROMFS, mapOf("Actor/Link.zar" to "b"))
        val available = listOf(a, b)
        fun artifactOf(order: List<ModRelease>): String {
            val plan = ModPlanner.plan(order.map { it.selection }, available, modEnvironment)
            assertEquals(order.map { it.selection.id }, plan.releases.map { it.selection.id })
            assertEquals(2, plan.files.size)
            return plan.files.first { it.destination.endsWith("link.zar", ignoreCase = true) }.artifact
        }
        assertEquals(b.components.single().artifact!!.sha256, artifactOf(listOf(a, b)))
        assertEquals(a.components.single().artifact!!.sha256, artifactOf(listOf(b, a)))
        assertEquals(mapOf("b" to ModLayering(1, 0), "a" to ModLayering(0, 1)), ModPlanner.layering(listOf(a, b)))
        // Who takes what from whom, for the lines of the detail panel; swapping the order swaps the sides.
        assertEquals(listOf(ModOverride("b", "a", 1)), ModPlanner.overrides(listOf(a, b)))
        assertEquals(listOf(ModOverride("a", "b", 1)), ModPlanner.overrides(listOf(b, a)))
        // The same content, or other files, need no order and the fingerprints do not depend on it.
        val same = layered("same", ModPlanner.ROMFS, mapOf("actor/link.zar" to "a"))
        val other = layered("other", ModPlanner.ROMFS, mapOf("elsewhere.bin" to "o"))
        for (neutral in listOf(same, other)) {
            assertEquals(emptyList(), ModPlanner.competing(listOf(a, neutral), false))
            assertEquals(ModPlanner.fingerprint(listOf(a, neutral), false), ModPlanner.fingerprint(listOf(neutral, a), false))
        }
    }

    @Test
    fun fingerprintsOfCompetingModsMatchTheServer() {
        // Vectors produced by the server's mod_plan.fingerprint, backend/tests/test_mods.py.
        val a = layered("a", ModPlanner.ROMFS, mapOf("actor/link.zar" to "a", "x.bin" to "a"))
        val b = layered("b", ModPlanner.ROMFS, mapOf("actor/link.zar" to "b"))
        val t = layered("t", ModPlanner.TEXTURES, mapOf("UI/x.png" to "t"))
        fun vectors(vararg order: ModRelease) = listOf(ModPlanner.fingerprint(order.toList(), false), ModPlanner.fingerprint(order.toList(), true))
        assertEquals(
            listOf("4e083abbb2f008b208983511865da5f3599952c300d0d44293121f95245a3748", "2d248fc1b7388480fb5a813200eda033406292bfcf34f16e8b243a6d18c38838"),
            vectors(a, b, t),
        )
        val reversed =
            listOf("1285d419b139fbd7eddaa7d697776a033b4cd087d8a48d420ea2518db497f9ea", "0dc5d84db8c0b9cb980488f121bd437897e8ff090a19fa454930e634ed4feedd")
        assertEquals(reversed, vectors(b, a, t))
        assertEquals(reversed, vectors(t, b, a))
    }

    @Test
    fun foldersAndFilesStillCollide() {
        val folder = layered("folder", ModPlanner.ROMFS, mapOf("actor" to "a"))
        val inside = layered("inside", ModPlanner.ROMFS, mapOf("actor/link.zar" to "b"))
        val problem = assertFailsWith<ModProblem> { ModPlanner.plan(listOf(folder.selection, inside.selection), listOf(folder, inside), modEnvironment) }
        assertEquals(ModReason.SAME_FOLDER, problem.reason)
    }

    @Test
    fun theListOrderKeepsTheProfilesLoadOrderAndTheStoredPlaceOfDisabledMods() {
        val mods = listOf("a", "b", "c", "d")
        assertEquals(mods, ModOrder.arrange(mods, emptyList(), emptyList()))
        // Stored by the player, then a new mod at the end; unknown mods are forgotten.
        assertEquals(listOf("c", "a", "b", "d"), ModOrder.arrange(mods, listOf("c", "gone", "a", "b"), emptyList()))
        // The enabled mods take their places back in the profile's order.
        assertEquals(listOf("c", "a", "b", "d"), ModOrder.arrange(mods, listOf("a", "c", "b", "d"), listOf("c", "a")))
        assertEquals(
            listOf("d", "b", "a", "c"),
            ModOrder.move(listOf("a", "b", "c", "d"), "d", 0).let {
                ModOrder.move(it, "a", 2).let { m -> ModOrder.move(m, "c", 3) }
            },
        )
        val selections = listOf(ModSelection("c", "1", "x"), ModSelection("a", "1", "x"))
        assertEquals(listOf("a", "c"), ModOrder.sort(selections, mods).map { it.id })
    }
}
