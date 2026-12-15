@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package ovh.verbois.retrohub.performance

import android.content.pm.ActivityInfo
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import ovh.verbois.retrohub.RetroHubApp
import ovh.verbois.retrohub.account.Account
import ovh.verbois.retrohub.api.ApiJson
import ovh.verbois.retrohub.api.LibraryGame
import ovh.verbois.retrohub.data.GameEntity
import ovh.verbois.retrohub.emulation.AppSettings
import ovh.verbois.retrohub.ui.AppShell
import ovh.verbois.retrohub.ui.HomeScreen
import ovh.verbois.retrohub.ui.UiController
import ovh.verbois.retrohub.ui.nav.Route
import ovh.verbois.retrohub.ui.theme.RetroHubTheme

/**
 * Real clock and real animations (run with the animation scales at 1): quick taps right then left on the home's
 * game row, sent through the input pipeline, each of which must move exactly one game and keep the focus on it.
 */
@RunWith(AndroidJUnit4::class)
class HomeRapidNavigationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val container get() = (instrumentation.targetContext.applicationContext as RetroHubApp).container
    private var scenario: ActivityScenario<ComponentActivity>? = null

    @After fun cleanup() {
        scenario?.close()
        runBlocking { container.database.games().clear() }
    }

    private fun roots(v: View): List<ViewRootForTest> = if (v is ViewRootForTest) {
        listOf(v)
    } else if (v is ViewGroup) {
        (0 until v.childCount).flatMap { roots(v.getChildAt(it)) }
    } else {
        emptyList()
    }

    /** Argument `async=1`: events are queued in order without waiting for the app, as a real pad's are. */
    private val async get() = InstrumentationRegistry.getArguments().getString("async") == "1"

    private fun key(code: Int, action: Int) {
        val now = SystemClock.uptimeMillis()
        val event = KeyEvent(now, now, action, code, 0, 0, 0, 0, 0, InputDevice.SOURCE_GAMEPAD)
        if (async) check(instrumentation.uiAutomation.injectInputEvent(event, false)) else instrumentation.sendKeySync(event)
    }

    private fun tap(code: Int, holdMillis: Long, gapMillis: Long) {
        key(code, KeyEvent.ACTION_DOWN)
        if (holdMillis > 0) Thread.sleep(holdMillis)
        key(code, KeyEvent.ACTION_UP)
        if (gapMillis > 0) Thread.sleep(gapMillis)
    }

    /** Keeps the main thread busy for [millis] of every frame, as a slower phone does (argument `load`, in ms). */
    private fun startLoad(millis: Long): () -> Unit {
        if (millis <= 0) return {}
        var running = true
        val choreographer = { android.view.Choreographer.getInstance() }
        val callback = object : android.view.Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                val end = SystemClock.uptimeMillis() + millis
                while (SystemClock.uptimeMillis() < end) Unit
                if (running) choreographer().postFrameCallback(this)
            }
        }
        instrumentation.runOnMainSync { choreographer().postFrameCallback(callback) }
        return { running = false }
    }

    private class Home(val activity: ComponentActivity, val ui: UiController)

    private fun start(): Home {
        runBlocking { container.start() }
        val count = 15
        runBlocking {
            container.settings.updateNow { AppSettings(setupDone = true, animatedBackground = false) }
            container.database.games().replaceAll(
                (0 until count).map { i ->
                    val g = LibraryGame(
                        "rapid-$i",
                        "rapid-$i",
                        title = "Jeu $i",
                        console = listOf("nes", "snes", "gb", "gba", "md", "n64")[i % 6],
                        favorite = i == 3,
                        lastPlayedAt = "2026-11-${(28 - i).toString().padStart(2, '0')}T10:00:00Z",
                    )
                    GameEntity(g.id, g.playGameId, g.title, g.console, g.favorite, g.lastPlayedAt, 0, i, ApiJson.encodeToString(LibraryGame.serializer(), g))
                },
            )
        }
        val deadline = SystemClock.uptimeMillis() + 20000
        while (container.library.games.value.size != count) {
            check(SystemClock.uptimeMillis() < deadline)
            Thread.sleep(20)
        }
        val started = ActivityScenario.launch(ComponentActivity::class.java).also { scenario = it }
        started.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        Thread.sleep(1200)
        lateinit var activity: ComponentActivity
        lateinit var ui: UiController
        started.onActivity { a ->
            activity = a
            a.setContent {
                val scope = rememberCoroutineScope()
                val controller = remember {
                    UiController(container, scope).also {
                        ui = it
                        it.selectHomeColumn("recent")
                    }
                }
                LocalInputModeManager.current.requestInputMode(InputMode.Keyboard)
                RetroHubTheme {
                    Box(Modifier.fillMaxSize()) {
                        AppShell(
                            controller,
                            Account("https://example.invalid", userId = "test", username = "Test", deviceId = "test", deviceName = "Test"),
                        ) { route ->
                            if (route == Route.Home) HomeScreen(controller)
                        }
                    }
                }
            }
        }
        instrumentation.setInTouchMode(false)
        Thread.sleep(2000)
        return Home(activity, ui)
    }

    private fun focusedTag(activity: ComponentActivity): String? = roots(activity.window.decorView).flatMap { it.semanticsOwner.getAllSemanticsNodes(false) }
        .firstOrNull { it.config.getOrElse(SemanticsProperties.Focused) { false } }?.config?.getOrElse(SemanticsProperties.TestTag) { "" }

    private fun settle() = Thread.sleep(700)

    @Test fun quickTapsRightThenLeftMoveOneGameEachAndKeepTheFocus() {
        val (activity, ui) = start().let { it.activity to it.ui }
        // Take the focus to the game row and start in the middle of the list.
        tap(KeyEvent.KEYCODE_DPAD_UP, 0, 300)
        tap(KeyEvent.KEYCODE_BUTTON_A, 0, 300)
        instrumentation.runOnMainSync { ui.selectHomeGame("rapid-7") }
        settle()
        val stopLoad = startLoad(InstrumentationRegistry.getArguments().getString("load")?.toLong() ?: 0L)
        val failures = mutableListOf<String>()
        for (hold in listOf(5L, 40L, 80L)) {
            for (gap in listOf(0L, 15L, 50L, 100L, 160L)) {
                instrumentation.runOnMainSync { ui.selectHomeGame("rapid-7") }
                settle()
                var expected = 7
                val moves = listOf(
                    3 to KeyEvent.KEYCODE_DPAD_RIGHT,
                    3 to KeyEvent.KEYCODE_DPAD_LEFT,
                    3 to KeyEvent.KEYCODE_DPAD_RIGHT,
                    3 to KeyEvent.KEYCODE_DPAD_LEFT,
                )
                for ((times, code) in moves) {
                    repeat(times) { tap(code, hold, gap) }
                    expected += if (code == KeyEvent.KEYCODE_DPAD_RIGHT) times else -times
                    settle()
                    val reached = ui.homeGame?.removePrefix("rapid-")?.toInt() ?: -1
                    val focus = focusedTag(activity)
                    if (reached != expected || focus != "home-game-rapid-$reached") {
                        failures +=
                            "hold $hold ms, gap $gap ms: $times ${if (code == KeyEvent.KEYCODE_DPAD_RIGHT) "right" else "left"} taps -> game $reached (expected $expected), focus on $focus"
                        instrumentation.runOnMainSync { ui.selectHomeGame("rapid-7") }
                        settle()
                        expected = 7
                    }
                }
            }
        }
        stopLoad()
        failures.forEach { Log.w("RetroHubRapid", it) }
        Log.i("RetroHubRapid", "failures=${failures.size}")
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun quickTapsRightThenLeftOnTheCategoryRowMoveOneCategoryEachAndKeepTheFocus() {
        val (activity, ui) = start().let { it.activity to it.ui }
        val keys = ui.home.value.columns.map { it.key }
        check(keys.size >= 5) { "Not enough categories: $keys" }
        val middle = keys.size / 2 - 1
        instrumentation.runOnMainSync { ui.selectHomeColumn(keys[middle]) }
        tap(KeyEvent.KEYCODE_DPAD_UP, 0, 300)
        settle()
        val stopLoad = startLoad(InstrumentationRegistry.getArguments().getString("load")?.toLong() ?: 0L)
        val failures = mutableListOf<String>()
        for (hold in listOf(5L, 40L, 80L)) {
            for (gap in listOf(0L, 15L, 50L, 100L, 160L)) {
                instrumentation.runOnMainSync {
                    ui.selectHomeColumn(keys[middle])
                    ui.homeCategoryLane = true
                }
                settle()
                var expected = middle
                val moves = listOf(
                    2 to KeyEvent.KEYCODE_DPAD_RIGHT,
                    2 to KeyEvent.KEYCODE_DPAD_LEFT,
                    2 to KeyEvent.KEYCODE_DPAD_RIGHT,
                    2 to KeyEvent.KEYCODE_DPAD_LEFT,
                )
                for ((times, code) in moves) {
                    repeat(times) { tap(code, hold, gap) }
                    expected += if (code == KeyEvent.KEYCODE_DPAD_RIGHT) times else -times
                    settle()
                    val reached = keys.indexOf(ui.homeColumn)
                    val focus = focusedTag(activity)
                    if (reached != expected || focus != "home-category-${keys[reached]}") {
                        failures +=
                            "hold $hold ms, gap $gap ms: $times ${if (code == KeyEvent.KEYCODE_DPAD_RIGHT) "right" else "left"} taps -> category $reached (expected $expected), focus on $focus"
                        instrumentation.runOnMainSync {
                            ui.selectHomeColumn(keys[middle])
                            ui.homeCategoryLane = true
                        }
                        settle()
                        expected = middle
                    }
                }
            }
        }
        stopLoad()
        failures.forEach { Log.w("RetroHubRapid", it) }
        Log.i("RetroHubRapid", "failures=${failures.size}")
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }
}
