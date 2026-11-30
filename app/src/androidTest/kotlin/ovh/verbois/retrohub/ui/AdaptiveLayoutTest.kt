package ovh.verbois.retrohub.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ovh.verbois.retrohub.RetroHubApp
import ovh.verbois.retrohub.api.ApiJson
import ovh.verbois.retrohub.api.LibraryGame
import ovh.verbois.retrohub.api.ModCatalogue
import ovh.verbois.retrohub.api.ModComponent
import ovh.verbois.retrohub.api.ModProfile
import ovh.verbois.retrohub.api.ModRelease
import ovh.verbois.retrohub.api.ModSelection
import ovh.verbois.retrohub.api.RomInfo
import ovh.verbois.retrohub.core.sha256
import ovh.verbois.retrohub.data.GameEntity
import ovh.verbois.retrohub.data.LocalRomEntity
import ovh.verbois.retrohub.emulation.GameLanguage
import ovh.verbois.retrohub.emulation.GameRotation
import ovh.verbois.retrohub.emulation.Region
import ovh.verbois.retrohub.emulation.ThemeMode
import ovh.verbois.retrohub.game.Cheat
import ovh.verbois.retrohub.library.DownloadState
import ovh.verbois.retrohub.library.Game
import ovh.verbois.retrohub.mods.ModLocalState
import ovh.verbois.retrohub.mods.ModPlanner
import ovh.verbois.retrohub.ui.components.ActionButtons
import ovh.verbois.retrohub.ui.components.ChoiceRow
import ovh.verbois.retrohub.ui.components.SettingsGroup
import ovh.verbois.retrohub.ui.home.GameCard
import ovh.verbois.retrohub.ui.icons.Lucide
import ovh.verbois.retrohub.ui.nav.Route
import ovh.verbois.retrohub.ui.nav.SettingsPage
import ovh.verbois.retrohub.ui.onboarding.SetupWizard
import ovh.verbois.retrohub.ui.onboarding.WelcomeScreen
import ovh.verbois.retrohub.ui.settings.SettingsScreen
import ovh.verbois.retrohub.ui.theme.Palette
import ovh.verbois.retrohub.ui.theme.RetroHubTheme
import java.io.File
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class AdaptiveLayoutTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val container get() = (instrumentation.targetContext.applicationContext as RetroHubApp).container

    @After
    fun restoreRotation() {
        runBlocking {
            container.database.roms().find("options-layout")?.let { container.database.roms().delete(it) }
            val keep = container.database.games().all().filter { it.id != "options-layout" }.map { it.id }
            container.database.games().deleteOthers(keep)
            container.settings.updateNow { it.copy(gameRotations = it.gameRotations - "options-layout") }
            container.fs.delete(modStatePath(), mustExist = false)
        }
        rule.settleOrientation(portrait = false)
        instrumentation.waitForIdleSync()
    }

    private fun modStatePath(): okio.Path {
        val account = container.account.account
        val owner = sha256((account?.let { "${it.server}\u0000${it.userId}" } ?: "signed-out").encodeToByteArray())
        return container.paths.root / "mods" / owner / "profiles" / (sha256("options-layout".encodeToByteArray()) + ".json")
    }

    @Test
    fun modsKeepUnsupportedPacksVisibleAndExplainCompatibilityInLandscape() {
        rule.settleOrientation(portrait = false)
        mods(840f)
        rule.onNodeWithTag("mod-camera-default").performScrollTo().performClick()
        rule.onNodeWithText("Ce mod ne fonctionne pas avec l’émulateur de cet appareil.").performScrollTo().assertIsDisplayed()
        assertNoClippedText()
        screenshot("mods-landscape")
    }

    @Test
    fun modsRemainReadableOnSmallDarkPortraitPhonesWithLargeText() {
        rule.settleOrientation(portrait = true)
        mods(320f, fontScale = 1.5f, dark = true)
        rule.onNodeWithTag("mod-camera-default").performScrollTo().assertIsDisplayed()
        assertNoClippedText()
        screenshot("mods-small-portrait-dark")
    }

    private fun mods(width: Float, fontScale: Float = 1f, dark: Boolean = false) {
        runBlocking {
            val game = LibraryGame(
                "options-layout",
                "options-layout",
                title = "Les aventures du voyageur des étoiles",
                console = "3ds",
                rom = RomInfo("a".repeat(64), 1, "3ds", "fixture.3ds", "/fixture", "0004000000033600"),
            )
            container.database.games().upsert(
                listOf(
                    GameEntity(
                        game.id, game.playGameId, game.title, game.console, false, null, 0, 0, ApiJson.encodeToString(LibraryGame.serializer(), game),
                    ),
                ),
            )
            val release = ModRelease(
                ModSelection("camera", "1"),
                "Caméra libre et commandes améliorées",
                author = "Créateur du pack",
                titleIds = listOf("0004000000033600"),
                romSha256 = listOf("a".repeat(64)),
                components = listOf(ModComponent(ModPlanner.CHEATS, cheats = listOf(Cheat("Caméra", "12345678 00000001")))),
            )
            val state = ModLocalState(catalogue = ModCatalogue(gameId = game.id, releases = listOf(release), profile = ModProfile()))
            val path = modStatePath()
            container.fs.createDirectories(path.parent!!)
            container.fs.write(path) { writeUtf8(ApiJson.encodeToString(ModLocalState.serializer(), state)) }
        }
        show(width, fontScale = fontScale, dark = dark) {
            val scope = rememberCoroutineScope()
            val controller = remember { UiController(container, scope) }
            SettingsScreen(controller, SettingsPage.MODS, "options-layout")
        }
        rule.waitUntil(5000) { rule.onAllNodesWithText("Caméra libre et commandes améliorées").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun welcomeIsCenteredOnSmallPortraitPhone() {
        rule.settleOrientation(portrait = true)
        show(320f) { WelcomeScreen {} }
        rule.onNodeWithText("Bienvenue sur RetroHub").assertIsDisplayed()
        val title = rule.onNodeWithText("Bienvenue sur RetroHub").fetchSemanticsNode().boundsInRoot
        val button = rule.onNodeWithText("Commencer").fetchSemanticsNode().boundsInRoot
        assertTrue(abs(title.center.x - button.center.x) < 2f)
        screenshot("welcome-small-portrait")
        assertNoClippedText()
    }

    @Test
    fun setupKeepsActionsAndLongUsernameReadableAtDoubleTextSize() {
        rule.settleOrientation(portrait = true)
        show(320f, fontScale = 2f) { SetupWizard(container, "Camille avec un nom de compte particulièrement long") }
        assertNoClippedText()
        rule.onNodeWithText("Continuer").assertIsDisplayed().performClick()
        rule.onNodeWithText("Continuer").assertIsDisplayed().performClick()
        rule.onNodeWithText("Données mobiles").performScrollTo().assertIsDisplayed()
        assertNoClippedText()
        screenshot("setup-comfort-large-text")
        rule.onNodeWithText("Continuer").assertIsDisplayed().performClick()
        rule.onNodeWithText("Découvrir ma bibliothèque").assertIsDisplayed()
        assertNoClippedText()
        screenshot("setup-ready-large-text")
    }

    @Test
    fun dsSettingsPreserveLabelsAndValuesOnSmallPhone() {
        rule.settleOrientation(portrait = true)
        show(320f, fontScale = 1.3f) {
            val scope = rememberCoroutineScope()
            val controller = remember { UiController(container, scope) }
            SettingsScreen(controller, SettingsPage.CONSOLE, "nds")
        }
        rule.onNodeWithText("Orientation").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Comme l’application").assertIsDisplayed()
        screenshot("settings-ds-small-portrait")
        assertNoClippedText()
        rule.onNodeWithText("Disposition des écrans").performScrollTo().assertIsDisplayed()
        assertNoClippedText()
    }

    @Test
    fun globalGameLocaleCanBeEditedOnASmallPhone() {
        rule.settleOrientation(portrait = true)
        val settings = container.settings
        val previous = settings.settings.value
        try {
            show(320f, fontScale = 1.3f) {
                val scope = rememberCoroutineScope()
                val controller = remember { UiController(container, scope) }
                SettingsScreen(controller, SettingsPage.GAME_LOCALE, null)
            }
            rule.onNodeWithText("Langue des jeux").performClick()
            rule.onNodeWithText("Anglais").performScrollTo().performClick()
            rule.onNodeWithText("Région des consoles").performClick()
            rule.onNodeWithText("Japon").performScrollTo().performClick()
            assertEquals(GameLanguage.ENGLISH, settings.settings.value.gameLanguage)
            assertEquals(Region.JAPAN, settings.settings.value.gameRegion)
            assertNoClippedText()
            screenshot("settings-game-locale-small-portrait")
        } finally {
            runBlocking { settings.updateNow { it.copy(gameLanguage = previous.gameLanguage, gameRegion = previous.gameRegion) } }
        }
    }

    @Test
    fun modernPresetAndAdvancedVideoCanBeSelectedOnASmallPhone() {
        rule.settleOrientation(portrait = true)
        val repo = container.settings
        val previous = repo.settings.value.consoles["psx"]
        try {
            runBlocking { repo.updateNow { it.copy(consoles = it.consoles - "psx") } }
            show(320f, fontScale = 1.3f) {
                val scope = rememberCoroutineScope()
                val controller = remember { UiController(container, scope).apply { nav.go(Route.Settings(SettingsPage.CONSOLE, "psx")) } }
                val route = controller.nav.current as Route.Settings
                androidx.compose.runtime.key(route) { SettingsScreen(controller, route.page, route.console) }
            }
            rule.onNodeWithText("Moderne").assertIsDisplayed()
            rule.onNodeWithText("Choisit le style de rendu des jeux.").assertIsDisplayed()
            rule.onNodeWithText("Expérience visuelle").performClick()
            rule.onNodeWithText("Original").assertIsDisplayed()
            rule.onNodeWithText("Automatique").assertDoesNotExist()
            rule.onNodeWithText("Expérience visuelle").performClick()
            rule.onNodeWithText("Réglages avancés").performScrollTo().performClick()
            rule.onNodeWithText("Ajuste la netteté des contours.").assertIsDisplayed()
            rule.onNodeWithText("Résolution interne").assertIsDisplayed().performClick()
            rule.onNodeWithText("×2").performScrollTo().performClick()
            assertEquals(2, repo.settings.value.console("psx").advancedVideo["pcsx_rearmed"]?.resolution)
            rule.onNodeWithText("Saut d’images").performScrollTo().assertIsDisplayed()
            assertNoClippedText()
            screenshot("settings-psx-advanced-small-portrait")
        } finally {
            runBlocking {
                repo.updateNow { settings ->
                    settings.copy(consoles = if (previous == null) settings.consoles - "psx" else settings.consoles + ("psx" to previous))
                }
            }
        }
    }

    @Test
    fun gameOptionsUseColumnsAndExposeRotationWithoutHidingGameActions() {
        rule.settleOrientation(portrait = false)
        gameOptions(840f)
        val image = rule.onNodeWithText("Rotation de l’image").fetchSemanticsNode().boundsInRoot
        val saves = rule.onNodeWithText("Sauvegardes").fetchSemanticsNode().boundsInRoot
        assertTrue("Save settings should use the right column", saves.left > image.right)
        rule.onNodeWithText("Supprimer du téléphone").assertIsDisplayed()
        rule.onNodeWithContentDescription("Rotation de l’image : 90°").performClick().assertIsSelected()
        assertEquals(GameRotation.RIGHT, container.settings.settings.value.gameRotations["options-layout"])
        assertNoClippedText()
        screenshot("game-options-landscape")
    }

    @Test
    fun gameOptionsStackOnSmallDarkPhonesAndKeepLongTitlesReadable() {
        rule.settleOrientation(portrait = true)
        gameOptions(320f, fontScale = 1.5f, dark = true)
        rule.onNodeWithContentDescription("Rotation de l’image : 270°").performScrollTo().performClick().assertIsSelected()
        assertNoClippedText()
        screenshot("game-options-small-portrait-dark")
        rule.onNodeWithText("Supprimer du téléphone").performScrollTo().assertIsDisplayed()
        assertNoClippedText()
    }

    private fun gameOptions(width: Float, fontScale: Float = 1f, dark: Boolean = false) {
        val title = "Programme d’entraînement cérébral du Dr Kawashima : Quel âge a votre cerveau ?"
        runBlocking {
            val game = LibraryGame("options-layout", "options-layout", title = title, console = "nds")
            container.database.games().upsert(
                listOf(GameEntity(game.id, game.playGameId, title, game.console, false, null, 0, 0, ApiJson.encodeToString(LibraryGame.serializer(), game))),
            )
            container.database.roms().upsert(
                LocalRomEntity(game.id, game.id, game.console, title, "unused-layout-fixture", "fixture", 1, "2026-11-12T00:00:00Z"),
            )
        }
        show(width, fontScale = fontScale, dark = dark) {
            val scope = rememberCoroutineScope()
            val controller = remember { UiController(container, scope) }
            SettingsScreen(controller, SettingsPage.GAME, "options-layout")
        }
        rule.waitUntil(5000) { rule.onAllNodesWithText("Supprimer du téléphone").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun recommendedBadgeAndLongTranslatedActionsReflowInRtlDarkTheme() {
        rule.settleOrientation(portrait = true)
        val option = "Dieselben Anzeigeeinstellungen wie auf diesem Telefon verwenden"
        val action = "Meine heruntergeladene Spielesammlung entdecken"
        show(320f, fontScale = 1.5f, rtl = true, dark = true) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                SettingsGroup {
                    ChoiceRow("Darstellung und Benutzeroberfläche", listOf(option), option, { it }, {}, icon = Lucide.Palette, recommended = option)
                }
                ActionButtons(action, {}, secondary = "Zur vorherigen Auswahl zurückkehren", primaryIcon = Lucide.Play)
            }
        }
        rule.onNodeWithText("Darstellung und Benutzeroberfläche").performClick()
        rule.onNodeWithText("Conseillé").performScrollTo().assertIsDisplayed()
        assertNoClippedText()
        rule.onNodeWithText(action).performScrollTo().assertIsDisplayed()
        assertNoClippedText()
        screenshot("long-labels-rtl-dark")
    }

    @Test
    fun downloadProgressStaysOnTheCoverAndUpdates() {
        rule.settleOrientation(portrait = true)
        var progress by mutableStateOf(DownloadState.Running(25, 100))
        val game = Game(LibraryGame("cover", "cover", title = "Jeu", console = "nds"), null)
        show(320f, fontScale = 1.6f) {
            GameCard(game, {}, Modifier.width(112.dp).testTag("cover"), download = progress)
        }
        val overlay = rule.onNodeWithTag("game-download-progress", useUnmergedTree = true)
        val cover = rule.onNodeWithTag("cover", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val bounds = overlay.fetchSemanticsNode().boundsInRoot
        assertTrue(bounds.top >= cover.top)
        assertTrue(abs(bounds.bottom - (cover.top + cover.width)) < 1f)
        assertEquals(0.25f, overlay.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current)
        rule.runOnIdle { progress = DownloadState.Running(75, 100) }
        assertEquals(0.75f, overlay.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current)
        screenshot("download-overlay")
    }

    @Test
    fun settingsRemainReadableOnWideLandscapeViewport() {
        rule.settleOrientation(portrait = false)
        show(840f) {
            val scope = rememberCoroutineScope()
            val controller = remember { UiController(container, scope) }
            SettingsScreen(controller, SettingsPage.APPEARANCE, null)
        }
        rule.onNodeWithText("Thème").performClick()
        rule.onNodeWithText("Choisit les couleurs de l’application.").assertIsDisplayed()
        rule.onNodeWithText("Conseillé").assertIsDisplayed()
        assertNoClippedText()
        screenshot("settings-wide-landscape")
    }

    private fun show(width: Float, fontScale: Float = 1f, rtl: Boolean = false, dark: Boolean = false, content: @Composable () -> Unit) {
        rule.setContent {
            BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                val pixels = with(LocalDensity.current) { maxWidth.toPx() }
                CompositionLocalProvider(
                    LocalDensity provides Density(pixels / width, fontScale),
                    LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                ) {
                    RetroHubTheme(if (dark) ThemeMode.DARK else ThemeMode.LIGHT) {
                        Box(Modifier.fillMaxSize().background(Palette.Background)) { content() }
                    }
                }
            }
        }
    }

    private fun assertNoClippedText() {
        val nodes = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()
        rule.runOnIdle {
            nodes.forEach { node ->
                val layouts = mutableListOf<TextLayoutResult>()
                node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
                layouts.forEach { layout ->
                    // Intrinsic measurement can leave unused paragraph width; check the actual glyph lines.
                    assertFalse("Clipped height: ${layout.layoutInput.text.text}", layout.didOverflowHeight)
                    repeat(layout.lineCount) { line ->
                        val lineWidth = layout.getLineRight(line) - layout.getLineLeft(line)
                        assertTrue(
                            "Clipped line: ${layout.layoutInput.text.text}; lineWidth=$lineWidth; width=${layout.size.width}",
                            lineWidth <= layout.size.width + 1f,
                        )
                        assertFalse("Ellipsis: ${layout.layoutInput.text.text}", layout.isLineEllipsized(line))
                    }
                }
            }
        }
    }

    private fun screenshot(name: String) {
        rule.waitForIdle()
        Thread.sleep(350)
        val dir = File(instrumentation.targetContext.getExternalFilesDir(null), "test-screens").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { stream ->
            check(instrumentation.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, stream))
        }
    }
}
