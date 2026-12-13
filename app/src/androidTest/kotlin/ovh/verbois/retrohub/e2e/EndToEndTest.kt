package ovh.verbois.retrohub.e2e

import android.graphics.Bitmap
import android.view.InputDevice
import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ovh.verbois.retrohub.MainActivity
import ovh.verbois.retrohub.RetroHubApp
import ovh.verbois.retrohub.account.AuthState
import ovh.verbois.retrohub.api.FEATURE_LIBRARY_EVENTS
import ovh.verbois.retrohub.emulation.InterfaceOrientation
import ovh.verbois.retrohub.emulation.ThemeMode
import ovh.verbois.retrohub.emulation.TouchPreset
import ovh.verbois.retrohub.game.GameActivity
import ovh.verbois.retrohub.ui.theme.Palette
import java.io.File

/**
 * Parcours complet sur le vrai backend (scripts/e2e-backend.py, adb reverse tcp:8011) :
 * appairage, catalogue, téléchargement vérifié, jeu NES qui rend des images, sauvegardes avec
 * appareil et date, conflit, sessions hors ligne puis renvoi (duplicate), révocation (401).
 * Lancé par scripts/test.sh e2e sur une application aux données effacées.
 */
@RunWith(AndroidJUnit4::class)
class EndToEndTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val serverUrl = InstrumentationRegistry.getArguments().getString("retrohubServer") ?: "http://127.0.0.1:8011"
    private val backend by lazy { Backend(serverUrl) }
    private val app get() = instrumentation.targetContext.applicationContext as RetroHubApp
    private val container get() = app.container
    private val deviceName = "Pixel e2e"
    private lateinit var journeyGameId: String

    @After
    fun restoreNetwork() {
        shell("svc wifi enable")
        shell("svc data enable")
    }

    @Test
    fun fullJourney() {
        val suffix = (System.currentTimeMillis() % 100_000).toString()
        val title = "Rétro Test $suffix"
        val rom = Backend.nesRom(suffix.hashCode())
        val gameId = backend.importRom("$title (FR).nes", rom)
        journeyGameId = gameId
        device.setOrientationLandscape()

        pairWithCode(backend.pairingCode())
        finishSetup()
        checkSettingsAndBackGesture()
        checkAccountAvatars()

        // Catalogue : le jeu importé arrive dans l’interface console.
        waitUntil(30_000, "jeu dans le catalogue") { container.library.games.value.any { it.title == title } }
        waitHome()
        screenshot("home-landscape")
        // Recent starts empty in the second column, between the catalogue and the console.
        waitFocusedTag("home-category-recent")
        rule.onNodeWithTag("home-category-favorites").assertDoesNotExist()
        pad(KeyEvent.KEYCODE_BUTTON_R1)
        rule.onNodeWithTag("home-game-$gameId").assertIsFocused()
        pad(KeyEvent.KEYCODE_BUTTON_R1)
        rule.onNodeWithTag("home-game-$gameId").assertIsFocused()
        rule.onNodeWithTag("home-category-downloads").assertDoesNotExist()
        pad(KeyEvent.KEYCODE_BUTTON_L1)
        rule.onNodeWithTag("home-category-recent").assertIsFocused()
        pad(KeyEvent.KEYCODE_BUTTON_L1)
        rule.onNodeWithTag("home-category-catalogue").assertIsFocused()
        pad(KeyEvent.KEYCODE_DPAD_DOWN)
        // The first card is the NES, the console of the journey's game.
        waitFocusedTag("home-catalogue-console-nes")
        pad(KeyEvent.KEYCODE_BUTTON_A)
        rule.onNodeWithTag("home-overlay").assertIsDisplayed()
        rule.onNodeWithTag("catalogue").assertIsDisplayed()
        // Start opens the filters panel; B closes it.
        // The grid takes the focus a moment after it is drawn.
        rule.waitUntil(15_000) {
            rule.onAllNodes(androidx.compose.ui.test.isFocused() and hasAnyAncestor(hasTestTag("catalogue-grid"))).fetchSemanticsNodes().isNotEmpty()
        }
        pad(KeyEvent.KEYCODE_BUTTON_START)
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("catalogue-filter-sheet").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("catalogue-filter-sheet").assertIsDisplayed()
        waitFocused("Derniers ajouts")
        pad(KeyEvent.KEYCODE_BUTTON_B)
        waitGoneTag("catalogue-filter-sheet")
        // Y opens the panel on its search field and starts typing; B closes the panel.
        pad(KeyEvent.KEYCODE_BUTTON_Y)
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("catalogue-search").fetchSemanticsNodes().isNotEmpty() }
        typeInto("catalogue-search", title, open = false)
        rule.onNodeWithTag("catalogue-search").performImeAction()
        pad(KeyEvent.KEYCODE_BUTTON_B)
        waitGoneTag("catalogue-filter-sheet")
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("catalogue-game-$gameId").fetchSemanticsNodes().isNotEmpty() }
        screenshot("catalogue-landscape")
        rule.onNodeWithTag("catalogue-game-$gameId").performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("console-game").fetchSemanticsNodes().isNotEmpty() }
        waitText("Télécharger ·", substring = true)
        screenshot("catalogue-game-landscape")
        assertTrue(container.downloads.states.value[gameId] == null)
        pad(KeyEvent.KEYCODE_BUTTON_B)
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("catalogue").fetchSemanticsNodes().isNotEmpty() }
        pad(KeyEvent.KEYCODE_BUTTON_B)
        waitHome()
        rule.onNodeWithTag("home-category-console:nes").performClick()

        // Changes imported while the app stays active arrive without a lifecycle restart.
        val liveEvents = container.serverStatus.value?.features?.contains(FEATURE_LIBRARY_EVENTS) == true
        if (liveEvents) {
            waitUntil(10_000, "flux de bibliothèque connecté") {
                rule.mainClock.advanceTimeBy(250)
                container.foregroundLibrary.streaming.value
            }
        }
        val liveTitle = "Ajout en direct $suffix"
        backend.importRom("$liveTitle (FR).nes", Backend.nesRom(suffix.hashCode() + 1))
        waitUntil(if (liveEvents) 8_000 else 30_000, "import reçu sans relancer l’application") {
            // Keep virtual time below the polling interval when the real stream is available.
            rule.mainClock.advanceTimeBy(if (liveEvents) 250 else 1_000)
            container.library.games.value.any { it.title == liveTitle }
        }
        if (liveEvents) assertTrue(container.foregroundLibrary.streaming.value)
        rule.runOnIdle { } // let the new game reach the home
        rule.onNodeWithTag("home-content").assertIsDisplayed()
        screenshot("library-landscape")
        // Recherche (bouton Y) : plein écran, le jeu du test quel que soit le contenu de la bibliothèque.
        pad(KeyEvent.KEYCODE_BUTTON_Y)
        typeInto("header-search-field", title, open = false)
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("search-result-$gameId").fetchSemanticsNodes().isNotEmpty() }
        screenshot("search-dropdown-landscape")
        rule.onNodeWithTag("header-search-field").performImeAction()
        waitFocusedTag("search-result-$gameId")
        pad(KeyEvent.KEYCODE_BUTTON_B)
        waitGoneTag("console-search")
        pad(KeyEvent.KEYCODE_BUTTON_Y)
        typeInto("header-search-field", title, open = false)
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("search-result-$gameId").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("header-search-field").performImeAction()
        waitFocusedTag("search-result-$gameId")
        pad(KeyEvent.KEYCODE_BUTTON_A)

        // A result opens the game page; its main action downloads the game, checked by SHA-256.
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("console-game").fetchSemanticsNodes().isNotEmpty() }
        waitText("Télécharger ·", substring = true)
        rule.onNodeWithTag("game-primary-action").performClick()
        waitUntil(60_000, "jeu téléchargé") { runBlocking { container.database.roms().find(gameId) } != null }
        val local = runBlocking { container.database.roms().find(gameId) }!!
        val expected = backend.game(gameId)["rom"]!!.jsonObject["sha256"]!!.jsonPrimitive.content
        assertEquals(expected, Backend.sha256(File(local.path).readBytes()))
        assertEquals(Backend.sha256(rom), expected)
        click("Ajouter aux favoris")
        waitUntil(10_000, "favori enregistré") { backend.game(gameId)["favorite"]!!.jsonPrimitive.content == "true" }
        pad(KeyEvent.KEYCODE_BUTTON_B)
        waitHome()
        // With a favorite, the Favoris column appears.
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("home-category-favorites").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("home-category-favorites").performClick()
        rule.onNodeWithTag("home-game-$gameId").assertIsDisplayed()
        rule.onNodeWithTag("home-favorite-$gameId", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("home-game-$gameId").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        pad(KeyEvent.KEYCODE_BUTTON_START)
        click("Retirer des favoris")
        waitUntil(10_000, "favori retiré") { backend.game(gameId)["favorite"]!!.jsonPrimitive.content == "false" }
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("home-category-favorites").fetchSemanticsNodes().isEmpty() }
        // The server update can arrive while the panel is still animating out.
        rule.waitUntil(5_000) { rule.activity.hasWindowFocus() }
        rule.onNodeWithTag("home-game-$gameId").assertIsDisplayed()
        screenshot("downloads-landscape")
        rule.onNodeWithTag("home-game-$gameId").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        pad(KeyEvent.KEYCODE_BUTTON_X)
        // The menu assigns focus after opening. Send directions once it owns focus.
        rule.waitUntil(5_000) {
            rule.onAllNodes(
                hasAnyAncestor(hasTestTag("xmb-options-panel")) and SemanticsMatcher.expectValue(SemanticsProperties.Focused, true),
            ).fetchSemanticsNodes().isNotEmpty()
        }
        focusDownTo("Supprimer du téléphone")
        pad(KeyEvent.KEYCODE_BUTTON_A)
        waitFocused("Annuler")
        pad(KeyEvent.KEYCODE_BUTTON_B)
        waitFocusedTag("home-game-$gameId")
        screenshot("selected-landscape")
        pad(KeyEvent.KEYCODE_BUTTON_SELECT)
        waitText("Fiche du jeu")
        rule.onNodeWithTag("home-overlay").assertDoesNotExist()
        pad(KeyEvent.KEYCODE_BUTTON_B)
        waitGoneTag("xmb-options-panel")
        openMenuFromHints()
        rule.onNodeWithTag("control-settings").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("console-settings").fetchSemanticsNodes().isNotEmpty() }
        waitFocusedTag("settings-section-account")
        pad(KeyEvent.KEYCODE_BUTTON_B)
        waitHome()
        instrumentation.setInTouchMode(true)
        openMenuFromHints()
        rule.onNodeWithTag("profile-menu").assertIsDisplayed()
        screenshot("profile-menu-landscape")
        val originalTheme = container.settings.settings.value.theme
        for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            runBlocking { container.settings.updateNow { it.copy(theme = mode) } }
            rule.waitUntil(5_000) { Palette.scheme.dark == (mode == ThemeMode.DARK) }
            screenshot("profile-menu-${mode.name.lowercase()}-landscape")
        }
        runBlocking { container.settings.updateNow { it.copy(theme = originalTheme) } }
        rule.waitForIdle()
        pad(KeyEvent.KEYCODE_BUTTON_B)
        waitGoneTag("profile-menu")
        instrumentation.setInTouchMode(false)
        rule.onNodeWithTag("home-game-$gameId").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        waitFocusedTag("home-game-$gameId")
        device.waitForIdle()
        pad(KeyEvent.KEYCODE_BUTTON_START)
        click("Fiche du jeu")
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("game-option-rotation").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("game-option-rotation").assertIsDisplayed()
        screenshot("game-options-landscape")
        device.setOrientationNatural()
        screenshot("game-options-portrait")
        device.pressBack()
        rule.onNodeWithTag("library-game-$gameId").performClick()
        waitText("Jouer")

        // Selecting the cover never starts a game; the explicit action does.
        device.setOrientationNatural()
        screenshot("selected-portrait")
        rule.onNodeWithTag("game-details").assertIsDisplayed()
        assertTrue(GameActivity.current?.get() == null)
        // Lancement du cœur NES : la vue émulateur rend des images. Au moins 10 s, pour compter.
        rule.onNodeWithTag("game-primary-action").performClick()
        waitFrames(120)
        if (liveEvents) {
            waitUntil(5_000, "flux suspendu pendant le jeu") { !container.foregroundLibrary.streaming.value }
        }
        device.setOrientationLandscape()
        Thread.sleep(11_000)
        screenshot("game-landscape")
        checkTouchPresets()
        // Rotation, advanced options and background saves also run against the optimized build.
        device.setOrientationNatural()
        waitFrames(180)
        screenshot("game-portrait")
        device.setOrientationLandscape()
        pad(KeyEvent.KEYCODE_MENU)
        waitFocusedTag("pause-resume")
        waitPauseLayout(portrait = false)
        screenshot("pause-landscape")
        device.setOrientationNatural()
        waitPauseLayout(portrait = true)
        screenshot("pause-portrait")
        device.setOrientationLandscape()
        waitFocusedTag("pause-resume")
        focusPauseIcon("pause-controls")
        pad(KeyEvent.KEYCODE_BUTTON_A)
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("controller-inspector").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("controller-inspector").assertIsDisplayed()
        instrumentation.sendKeySync(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_A, 0, 0, 0, 0, 0, InputDevice.SOURCE_GAMEPAD))
        rule.onNodeWithTag("touch-key-b").assertIsSelected()
        screenshot("controller-inspector-nes")
        instrumentation.sendKeySync(KeyEvent(0, 0, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_A, 0, 0, 0, 0, 0, InputDevice.SOURCE_GAMEPAD))
        rule.onNodeWithTag("touch-key-b").assertIsNotSelected()
        pad(KeyEvent.KEYCODE_BUTTON_MODE)
        waitFocusedTag("pause-controls")
        focusPauseIcon("pause-screens")
        pad(KeyEvent.KEYCODE_BUTTON_A)
        waitFocused("Disposition tactile")
        waitText("Palette de couleurs")
        pad(KeyEvent.KEYCODE_BUTTON_B)
        waitFocusedTag("pause-screens")
        pad(KeyEvent.KEYCODE_BUTTON_B)
        waitFrames((GameActivity.current?.get()?.frames?.value ?: 0) + 10)
        val gameIntent = android.content.Intent(GameActivity.current!!.get()!!.intent)
        device.pressHome()
        waitUntil(15_000, "sauvegarde au passage en arrière-plan") {
            runBlocking { container.saveStore.find(gameId, "state", 0)?.localSha != null }
        }
        instrumentation.runOnMainSync { rule.activity.startActivity(gameIntent) }
        // Use the controller's resume shortcut while the emulator surface is being reattached.
        waitUntil(15_000, "fenêtre du jeu au premier plan") { GameActivity.current?.get()?.hasWindowFocus() == true }
        val resumedFrame = GameActivity.current?.get()?.frames?.value ?: 0
        sendPad(KeyEvent.KEYCODE_BUTTON_B)
        waitFrames(resumedFrame + 10)

        // Une partie arrive du web pendant qu’on joue : conflit au retour.
        backend.putSave(gameId, "state", 1, "partie depuis le web".encodeToByteArray())
        saveStateInSlot(1)
        quitGame()

        // La sauvegarde automatique part avec l’appareil et l’heure de la partie.
        waitUntil(60_000, "sauvegarde automatique sur le serveur") {
            backend.saves(gameId).any { it["kind"]!!.jsonPrimitive.content == "state" && it["slot"]!!.jsonPrimitive.content == "0" }
        }
        val auto = backend.saves(gameId).first {
            it["kind"]!!.jsonPrimitive.content == "state" && it["slot"]!!.jsonPrimitive.content == "0"
        }
        assertEquals(deviceName, auto["device"]!!.jsonObject["name"]!!.jsonPrimitive.content)
        assertTrue(auto["played_at"]!!.jsonPrimitive.content.isNotBlank())

        // Conflit : les deux versions côte à côte, le joueur garde celle du téléphone.
        waitUntil(60_000, "conflit détecté") { runBlocking { container.saveStore.find(gameId, "state", 1)?.inConflict == true } }
        touchPrimaryAction()
        waitText("Quelle partie reprendre ?", timeout = 20_000)
        click("Choisir")
        waitText("Sur ce téléphone")
        waitText("Sur le serveur")
        screenshot("conflict-landscape")
        rule.onAllNodesWithText("Garder celle-ci")[0].performScrollTo().performClick()
        waitUntil(30_000, "choix envoyé") {
            runBlocking {
                container.saveStore.find(gameId, "state", 1)?.let {
                    !it.inConflict &&
                        !it.pendingUpload
                } ==
                    true
            }
        }
        val kept = File(container.saveStore.file(gameId, "state", 1).toString()).readBytes()
        val slot1 = backend.saves(gameId).first {
            it["kind"]!!.jsonPrimitive.content == "state" && it["slot"]!!.jsonPrimitive.content == "1"
        }
        assertEquals(Backend.sha256(kept), slot1["sha256"]!!.jsonPrimitive.content)
        assertEquals(deviceName, slot1["device"]!!.jsonObject["name"]!!.jsonPrimitive.content)
        pad(KeyEvent.KEYCODE_BUTTON_B)

        // Sessions hors ligne : réseau coupé, la session attend ; réseau rétabli, la file se vide.
        val playedBefore = backend.game(gameId)["played_seconds"]!!.jsonPrimitive.content.toLong()
        shell("svc wifi disable")
        shell("svc data disable")
        waitUntil(30_000, "hors ligne") { !container.platform.online.value }
        // Déjà joué : la carte « Reprendre » apparaît, et le jeu se lance sans réseau.
        waitText("Reprendre")
        touchPrimaryAction()
        waitFrames(60)
        Thread.sleep(12_000)
        val guideDown = android.os.SystemClock.uptimeMillis()
        instrumentation.sendKeySync(
            KeyEvent(guideDown, guideDown, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_MODE, 0, 0, 0, 0, 0, InputDevice.SOURCE_GAMEPAD),
        )
        Thread.sleep(3200)
        instrumentation.sendKeySync(
            KeyEvent(
                guideDown, android.os.SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_MODE,
                0, 0, 0, 0, 0, InputDevice.SOURCE_GAMEPAD,
            ),
        )
        rule.waitUntil(15_000) {
            runCatching {
                rule.onNodeWithTag("home-content", useUnmergedTree = true).assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        rule.onNodeWithTag("home-content", useUnmergedTree = true).assertIsDisplayed()
        waitUntil(15_000, "session en file") { runBlocking { container.database.sessions().count() } >= 1 }
        val queued = runBlocking { container.database.sessions().oldest(10) }
        Thread.sleep(3_000)
        assertEquals(playedBefore, backend.game(gameId)["played_seconds"]!!.jsonPrimitive.content.toLong())
        shell("svc wifi enable")
        shell("svc data enable")
        waitUntil(90_000, "file des sessions vidée") { runBlocking { container.database.sessions().count() } == 0 }
        assertTrue(backend.game(gameId)["played_seconds"]!!.jsonPrimitive.content.toLong() >= playedBefore + 10)
        val again = queued.first()
        val duplicate =
            backend.postSessions(
                """{"sessions":[{"client_id":"${again.clientId}","game_id":"${again.gameId}","started_at":"${again.startedAt}","ended_at":"${again.endedAt}","played_seconds":${again.playedSeconds}}]}""",
            )
        assertEquals("duplicate", duplicate["results"]!!.jsonArray.single().jsonObject["status"]!!.jsonPrimitive.content)

        // Révocation sur le web : le prochain appel reçoit 401, l’application revient à la connexion.
        val id = backend.devices().first { it["name"]!!.jsonPrimitive.content == deviceName }["id"]!!.jsonPrimitive.content
        backend.revoke(id)
        runBlocking { container.sync.syncNow() }
        waitUntil(30_000, "retour à la connexion") { container.account.auth.value is AuthState.SignedOut }
        waitText("Relier ce téléphone")
        waitText("n’est plus connecté", substring = true)
        screenshot("signed-out-landscape")
    }

    // ---- Étapes -------------------------------------------------------------------------------

    private fun pairWithCode(code: String) {
        waitText("Commencer")
        device.setOrientationNatural()
        screenshot("welcome-portrait")
        click("Commencer")
        device.setOrientationLandscape()
        rule.waitForIdle()
        Thread.sleep(350)
        typeInto("server-field", serverUrl)
        rule.onNodeWithTag("server-field").performImeAction()
        waitText("Relier ce téléphone")
        // Denial leaves manual entry available; then exercise the registered camera-result flow.
        click("Code QR")
        val deny = device.wait(
            androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.res("com.android.permissioncontroller:id/permission_deny_button")),
            5_000,
        )
        if (deny != null) {
            // The system permission window and IME can still be changing bounds when its
            // accessibility node first appears. Wait, then resolve the button's current bounds.
            device.waitForIdle()
            checkNotNull(device.findObject(androidx.test.uiautomator.By.res("com.android.permissioncontroller:id/permission_deny_button"))).click()
            waitText("Autorisez la caméra", substring = true)
        }
        instrumentation.uiAutomation.grantRuntimePermission(instrumentation.targetContext.packageName, android.Manifest.permission.CAMERA)
        val result = android.content.Intent().putExtra("SCAN_RESULT", code).putExtra("SCAN_RESULT_FORMAT", "QR_CODE")
        val monitor = instrumentation.addMonitor(
            ovh.verbois.retrohub.PairingScanActivity::class.java.name,
            android.app.Instrumentation.ActivityResult(android.app.Activity.RESULT_OK, result),
            true,
        )
        try {
            click("Code QR")
            rule.waitUntil(10_000) { rule.onAllNodesWithText(code).fetchSemanticsNodes().isNotEmpty() }
        } finally {
            instrumentation.removeMonitor(monitor)
        }
        typeInto("device-name-field", deviceName, clear = true)
        rule.onNodeWithTag("device-name-field").performImeAction()
        click("Relier cet appareil")
    }

    private fun finishSetup() {
        waitText("Bienvenue,", timeout = 20_000, substring = true)
        device.setOrientationNatural()
        rule.onNodeWithText("Orientation de l’interface").performScrollTo().performClick()
        waitText("Paysage")
        click("Portrait")
        rule.waitUntil(5_000) {
            container.settings.settings.value.interfaceOrientation == InterfaceOrientation.PORTRAIT &&
                rule.activity.requestedOrientation == android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        }
        rule.onNodeWithText("Orientation de l’interface").performScrollTo().performClick()
        click("Système")
        rule.waitUntil(5_000) {
            container.settings.settings.value.interfaceOrientation == InterfaceOrientation.SYSTEM &&
                rule.activity.requestedOrientation == android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        screenshot("setup-play-portrait")
        click("Continuer")
        waitText("Performances")
        click("Continuer")
        waitText("Confort")
        screenshot("setup-comfort-portrait")
        click("Continuer")
        waitText("Découvrir ma bibliothèque")
        screenshot("setup-ready-portrait")
        click("Découvrir ma bibliothèque")
        device.setOrientationLandscape()
    }

    private fun checkSettingsAndBackGesture() {
        waitHome()
        openMenuFromHints()
        rule.onNodeWithTag("control-settings").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("console-settings").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("settings-section-consoles").performScrollTo().performClick()
        click("Nintendo DS")
        device.setOrientationNatural()
        screenshot("settings-ds-portrait")
        shell("cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural")
        // After a rotation, the system only accepts edge gestures once its navigation insets settle.
        Thread.sleep(6_000)
        // In landscape the sections live in one page: back from the console lands on the settings.
        immersiveBackGesture("Paramètres")
        click("Apparence")
        click("Thème")
        waitText("Conseillé")
        screenshot("appearance-portrait")
        device.pressBack()
        click("Affichage")
        waitText("Orientation en jeu")
        device.pressBack()
        click("Commandes")
        rule.onNodeWithText("Compacte").performScrollTo()
        screenshot("touch-presets-settings-portrait")
        device.pressBack()
        device.pressBack()
        click("Accueil")
        waitHome(console = false)
        device.setOrientationLandscape()
    }

    private fun checkAccountAvatars() {
        if (container.serverStatus.value?.features?.contains("account_avatars") != true) return
        val catalogue = backend.avatarCatalogue()
        val defaultId = catalogue["default_avatar"]!!.jsonObject["id"]!!.jsonPrimitive.content
        val target = catalogue["avatars"]!!.jsonArray.map { it.jsonObject }.first { it["id"]!!.jsonPrimitive.content != defaultId }
        val targetId = target["id"]!!.jsonPrimitive.content
        openMenuFromHints()
        rule.onNodeWithTag("control-account").performClick()
        click("Ouvrir le compte")
        click("Photo de profil")
        waitText("Par défaut")
        rule.onNodeWithTag("account-avatar-$targetId").performScrollTo().performClick()
        screenshot("account-avatars-landscape")
        click("Enregistrer")
        rule.waitUntil(10_000) { container.account.account?.avatar?.id == targetId }
        waitGone("Enregistrer")
        assertEquals(targetId, backend.accountAvatar()["id"]!!.jsonPrimitive.content)
        click("Photo de profil")
        waitText("Par défaut")
        rule.onNodeWithTag("account-avatar-default").performScrollTo().performClick()
        click("Enregistrer")
        rule.waitUntil(10_000) { container.account.account?.avatar?.id == defaultId }
        waitGone("Enregistrer")
        assertEquals(defaultId, backend.accountAvatar()["id"]!!.jsonPrimitive.content)
        closePages()
    }

    private fun waitPauseLayout(portrait: Boolean) {
        rule.waitUntil(5000) {
            runCatching {
                if (!portrait) {
                    // The band: one row of round icons, from Reprendre to Quitter, all on screen.
                    val resume = rule.onNodeWithTag("pause-resume", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                    val save = rule.onNodeWithTag("pause-save", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                    val quit = rule.onNodeWithTag("pause-quit", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                    return@runCatching resume.left >= 0f && quit.right <= device.displayWidth && quit.bottom <= device.displayHeight &&
                        save.left > resume.right && quit.left > save.right && kotlin.math.abs(quit.top - resume.top) < 6f
                }
                val resume = rule.onNodeWithText("Reprendre").fetchSemanticsNode().boundsInRoot
                val save = rule.onNodeWithText("Sauvegarder la partie").fetchSemanticsNode().boundsInRoot
                val load = rule.onNodeWithText("Charger une partie").fetchSemanticsNode().boundsInRoot
                val quit = rule.onNodeWithText("Quitter").fetchSemanticsNode().boundsInRoot
                val panel = rule.onNodeWithTag("pause-menu").fetchSemanticsNode().boundsInRoot
                quit.bottom <= panel.bottom && save.left > resume.right && kotlin.math.abs(save.top - resume.top) < 6f && load.top > resume.bottom
            }.getOrDefault(false)
        }
    }

    private fun saveStateInSlot(slot: Int) {
        pad(KeyEvent.KEYCODE_MENU)
        waitFocusedTag("pause-resume")
        focusPauseIcon("pause-save")
        pad(KeyEvent.KEYCODE_BUTTON_A)
        waitText("Emplacement $slot")
        waitFocused("Emplacement 1")
        repeat(slot - 1) { pad(KeyEvent.KEYCODE_DPAD_RIGHT) }
        rule.onNodeWithText("Emplacement $slot").assertIsFocused()
        pad(KeyEvent.KEYCODE_BUTTON_A)
        waitGone("Choisissez un emplacement")
        Thread.sleep(500)
    }

    private fun checkTouchPresets() {
        for (preset in listOf(TouchPreset.OVERLAY, TouchPreset.COMPACT, TouchPreset.COMFORT)) {
            val current = container.settings.settings.value.console("nes").touchPreset ?: container.settings.settings.value.touchPreset
            pad(KeyEvent.KEYCODE_MENU)
            waitFocusedTag("pause-resume")
            focusPauseIcon("pause-screens")
            pad(KeyEvent.KEYCODE_BUTTON_A)
            waitFocused("Disposition tactile")
            pad(KeyEvent.KEYCODE_BUTTON_A)
            val delta = preset.ordinal - current.ordinal
            repeat(kotlin.math.abs(delta)) { pad(if (delta > 0) KeyEvent.KEYCODE_DPAD_DOWN else KeyEvent.KEYCODE_DPAD_UP) }
            pad(KeyEvent.KEYCODE_BUTTON_A)
            rule.waitUntil(5_000) { container.settings.settings.value.console("nes").touchPreset == preset }
            waitUntil(5_000, "fermeture du choix de disposition tactile") { GameActivity.current?.get()?.hasWindowFocus() == true }
            pad(KeyEvent.KEYCODE_BUTTON_B)
            waitFocusedTag("pause-screens")
            pad(KeyEvent.KEYCODE_BUTTON_B)
            waitFrames((GameActivity.current?.get()?.frames?.value ?: 0) + 10)
            val dock = rule.onNodeWithTag("game-utility-dock", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertTrue(dock.left > device.displayWidth * 0.7f && dock.top < device.displayHeight * 0.15f)
            screenshot("touch-${preset.name.lowercase()}-landscape")
        }
    }

    private fun touchPrimaryAction() {
        // Compose can be idle before Android finishes the native activity's window transition.
        device.waitForIdle()
        rule.onNodeWithTag("header-search-field").assertDoesNotExist()
        val portrait = device.displayHeight > device.displayWidth
        val bounds = rule.onNodeWithTag(if (portrait) "game-primary-action" else "home-game-$journeyGameId").fetchSemanticsNode().boundsInWindow
        assertTrue(device.click(bounds.center.x.toInt(), bounds.center.y.toInt()))
        rule.waitForIdle()
    }

    private fun quitGame() {
        pad(KeyEvent.KEYCODE_MENU)
        waitFocusedTag("pause-resume")
        focusPauseIcon("pause-quit")
        pad(KeyEvent.KEYCODE_BUTTON_A)
        // Confirmation : le bouton de la fenêtre est le dernier « Quitter » affiché.
        waitText("Quitter la partie ?")
        pad(KeyEvent.KEYCODE_BUTTON_B)
        waitGone("Quitter la partie ?")
        waitFocusedTag("pause-quit")
        pad(KeyEvent.KEYCODE_BUTTON_A)
        waitText("Quitter la partie ?")
        rule.waitUntil(5_000) {
            val nodes = rule.onAllNodesWithText("Quitter").fetchSemanticsNodes()
            nodes.lastOrNull()?.let { runCatching { it.config[SemanticsProperties.Focused] }.getOrDefault(false) } == true
        }
        pad(KeyEvent.KEYCODE_BUTTON_A)
        waitUntil(20_000, "fin de la partie") { GameActivity.current?.get()?.isDestroyed != false }
        rule.waitUntil(10_000) { rule.activity.hasWindowFocus() }
        rule.waitForIdle()
    }

    private fun waitFrames(count: Long) = waitUntil(30_000, "images du cœur") {
        // Game content is composed after asynchronous ROM preparation. Keep the test frame clock
        // advancing until that new activity has drawn; native frames are still counted separately.
        rule.waitForIdle()
        (GameActivity.current?.get()?.frames?.value ?: 0) >= count
    }

    // ---- Outils -------------------------------------------------------------------------------

    private fun waitText(text: String, timeout: Long = 15_000, substring: Boolean = false) {
        try {
            rule.waitUntil(timeout) {
                try {
                    rule.onAllNodesWithText(text, substring = substring, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
                } catch (_: IllegalStateException) {
                    false // Activity transitions can temporarily have no Compose root.
                }
            }
        } catch (error: Throwable) {
            screenshot("echec-attente")
            throw AssertionError("Texte absent : « $text »", error)
        }
    }

    private fun immersiveBackGesture(expected: String) {
        // Android can consume the first edge swipes to reveal transient system bars.
        repeat(8) {
            device.swipe(1, device.displayHeight / 2, device.displayWidth / 3, device.displayHeight / 2, 25)
            try {
                rule.waitUntil(1500) { rule.onAllNodesWithText(expected).fetchSemanticsNodes().isNotEmpty() }
                return
            } catch (_: androidx.compose.ui.test.ComposeTimeoutException) { }
        }
        waitText(expected)
    }

    /** Console text fields: A (here a tap) starts typing, then the field takes the text. */
    private fun typeInto(tag: String, text: String, clear: Boolean = false, open: Boolean = true) {
        try {
            rule.waitUntil(15_000) { rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        } catch (error: Throwable) {
            screenshot("echec-champ")
            val texts = runCatching {
                rule.onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = true).fetchSemanticsNodes()
                    .mapNotNull { node ->
                        node.config.getOrElseNullable(SemanticsProperties.TestTag) { null }
                            ?: node.config.getOrElseNullable(SemanticsProperties.Text) { null }?.joinToString()
                    }
            }.getOrDefault(emptyList())
            throw AssertionError("Champ absent : $tag. À l’écran : $texts", error)
        }
        if (open) rule.onNodeWithTag(tag).performScrollTo().performClick()
        rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag(tag) and hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        val field = rule.onNode(hasTestTag(tag) and hasSetTextAction())
        if (clear) field.performTextClearance()
        field.performTextInput(text)
    }

    private fun waitFocusedTag(tag: String) {
        try {
            rule.waitUntil(5_000) {
                runCatching { rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.Focused] }.getOrDefault(false)
            }
        } catch (error: Throwable) {
            screenshot("echec-focus")
            throw AssertionError("Focus absent : $tag", error)
        }
    }

    private fun waitGoneTag(tag: String) = rule.waitUntil(15_000) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty() }

    private fun waitGone(text: String, substring: Boolean = false) = rule.waitUntil(15_000) {
        rule.onAllNodesWithText(text, substring = substring, useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
    }

    /** B until no page covers the home (a settings section takes two: section, then page). */
    private fun closePages() {
        repeat(4) {
            if (rule.onAllNodesWithTag("home-overlay").fetchSemanticsNodes().isEmpty()) return@repeat
            pad(KeyEvent.KEYCODE_BUTTON_B)
            rule.waitForIdle()
        }
        waitHome()
    }

    private fun waitHome(console: Boolean = true) {
        rule.waitUntil(15_000) {
            // The home stays composed under pages: it is only « back » once no page covers it.
            rule.onAllNodesWithTag("home-overlay").fetchSemanticsNodes().isEmpty() &&
                rule.onAllNodesWithTag("home-content", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() &&
                rule.onAllNodesWithTag("home-categories").fetchSemanticsNodes().isNotEmpty() == console
        }
    }

    private fun click(text: String, substring: Boolean = false) {
        waitText(text, substring = substring)
        val node = rule.onAllNodesWithText(text, substring = substring)[0]
        // Le clavier logiciel peut masquer le bouton : on le fait d’abord défiler à l’écran.
        runCatching { node.performScrollTo() }
        node.performClick()
        rule.waitForIdle()
    }

    /** The landscape home has no header buttons: the menu opens from its hint (Guide). */
    private fun openMenuFromHints() {
        clickDescription("Guide : Menu")
    }

    private fun clickDescription(description: String) {
        rule.waitUntil(15_000) { rule.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithContentDescription(description)[0].performClick()
        rule.waitForIdle()
    }

    private fun waitFocused(text: String) {
        rule.waitUntil(5_000) {
            runCatching {
                rule.onNode(hasText(text) or hasContentDescription(text)).fetchSemanticsNode().config[SemanticsProperties.Focused]
            }.getOrDefault(false)
        }
    }

    private fun focusDownTo(text: String) {
        // Scan each column in both directions, including the pause menu's three-column grid.
        repeat(4) { column ->
            repeat(14) {
                if (runCatching { rule.onNodeWithText(text).fetchSemanticsNode().config[SemanticsProperties.Focused] }.getOrDefault(false)) return
                pad(if (column % 2 == 0) KeyEvent.KEYCODE_DPAD_DOWN else KeyEvent.KEYCODE_DPAD_UP)
            }
            pad(KeyEvent.KEYCODE_DPAD_RIGHT)
        }
        rule.onNodeWithText(text).assertIsFocused()
    }

    /** Moves right along the landscape pause band until the icon with this tag has the focus. */
    private fun focusPauseIcon(tag: String) {
        repeat(12) {
            if (runCatching {
                    rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.Focused]
                }.getOrDefault(false)
            ) {
                return
            }
            pad(KeyEvent.KEYCODE_DPAD_RIGHT)
        }
        waitFocusedTag(tag)
    }

    private fun waitUntil(timeout: Long, what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeout
        while (System.currentTimeMillis() < deadline) {
            if (runCatching(condition).getOrDefault(false)) return
            Thread.sleep(300)
        }
        val game = GameActivity.current?.get()
        android.util.Log.e(
            "RetroHubE2E",
            "Timeout $what: frames=${game?.frames?.value}, lifecycle=${game?.lifecycle?.currentState}, finishing=${game?.isFinishing}, destroyed=${game?.isDestroyed}",
        )
        screenshot("echec-attente")
        throw AssertionError("Délai dépassé : $what (frames=${game?.frames?.value}, lifecycle=${game?.lifecycle?.currentState})")
    }

    private fun pad(code: Int) {
        sendPad(code)
        rule.waitForIdle()
    }

    /** Un appui de manette (KeyEvent avec la source gamepad). */
    private fun sendPad(code: Int) {
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            instrumentation.sendKeySync(KeyEvent(0, 0, action, code, 0, 0, 0, 0, 0, InputDevice.SOURCE_GAMEPAD))
        }
    }

    private fun shell(command: String) {
        val output = device.executeShellCommand(command)
        android.util.Log.i("RetroHubE2E", "$command → $output")
    }

    /** Capture d’écran, récupérée par scripts/test.sh dans build/screens/. */
    private fun screenshot(name: String) {
        rule.waitForIdle()
        Thread.sleep(600)
        val dir = File(instrumentation.targetContext.getExternalFilesDir(null), "screens").apply { mkdirs() }
        val target = File(dir, "$name.png")
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
        if (bitmap != null) {
            target.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } else {
            // Capture the guest frame when UiAutomation cannot obtain its hardware buffer.
            android.os.ParcelFileDescriptor.AutoCloseInputStream(
                instrumentation.uiAutomation.executeShellCommand("screencap -p"),
            ).use { source -> target.outputStream().use { source.copyTo(it) } }
            check(android.graphics.BitmapFactory.decodeFile(target.path) != null) { "Capture unavailable: $name" }
        }
    }

    @Suppress("unused")
    private val headings = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
}
