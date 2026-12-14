package ovh.verbois.retrohub.game

import android.content.Intent
import android.os.SystemClock
import android.view.KeyEvent
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import ovh.verbois.retrohub.RetroHubApp
import ovh.verbois.retrohub.api.ApiJson
import ovh.verbois.retrohub.core.sha256
import ovh.verbois.retrohub.emulation.DsLayout
import ovh.verbois.retrohub.emulation.GameLayouts
import ovh.verbois.retrohub.emulation.GameRotation
import ovh.verbois.retrohub.emulation.Orientation
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Real melonDS lifecycle regression, using an original, generated homebrew cartridge. */
@RunWith(AndroidJUnit4::class)
class DsLifecycleTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val container get() = (context.applicationContext as RetroHubApp).container
    private val device = UiDevice.getInstance(instrumentation)

    @Test
    fun dsImageRotatesWithoutCroppingOrChangingItsProportions() {
        device.setOrientationNatural()
        val dir = File(context.filesDir, "ds-rotation-test").apply { mkdirs() }
        val rom = File(dir, "screen.nds").apply { writeBytes(cartridge()) }
        val plan = LaunchPlan(
            "ds-rotation", "ds-rotation", "Rotation Nintendo DS", "nds", "melonds", rom.path, sha256(rom.readBytes()),
            File(dir, "system").apply { mkdirs() }.path, File(dir, "saves").apply { mkdirs() }.path, File(dir, "battery.sav").path, false,
            options = mapOf(
                "melonds_boot_directly" to "enabled",
                "melonds_screen_layout" to "Top/Bottom",
            ),
            orientation = Orientation.PORTRAIT,
        )
        val intent = Intent(context, GameActivity::class.java).putExtra(GameActivity.EXTRA_PLAN, ApiJson.encodeToString(LaunchPlan.serializer(), plan))
        try {
            ActivityScenario.launch<GameActivity>(intent).use {
                waitForFrames(30)
                for (ds in listOf(DsLayout.STACKED, DsLayout.SIDE_BY_SIDE)) {
                    openPauseMenu()
                    click("Image et écrans")
                    click(runBlocking { getString(ds.label) })
                    waitForMenuClosed()
                    for (rotation in GameRotation.entries) {
                        openPauseMenu()
                        click("Image et écrans")
                        click(rotation.label)
                        val frame = GameActivity.current?.get()?.frames?.value ?: 0
                        device.pressBack()
                        assertTrue("Returned to pause actions", (findAction("Reprendre", 5_000) != null))
                        device.pressBack()
                        waitForMenuClosed()
                        waitForFrames(frame + 10)
                        val bitmap = instrumentation.uiAutomation.takeScreenshot()
                        val unit = 48f * context.resources.displayMetrics.density
                        val layout = GameLayouts.compute(
                            bitmap.width.toFloat(),
                            bitmap.height.toFloat(),
                            rotation.aspect(GameLayouts.dsAspect(ds)),
                            true,
                            controlsUnit = unit,
                        )
                        var left = bitmap.width
                        var right = 0
                        var top = bitmap.height
                        var bottom = 0
                        val pixels = IntArray(bitmap.width * bitmap.height)
                        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                        pixels.forEachIndexed { index, color ->
                            if (android.graphics.Color.green(color) > 160 &&
                                android.graphics.Color.red(color) < 80 && android.graphics.Color.blue(color) < 80
                            ) {
                                val x = index % bitmap.width
                                val y = index / bitmap.width
                                left = minOf(left, x)
                                right = maxOf(right, x)
                                top = minOf(top, y)
                                bottom = maxOf(bottom, y)
                            }
                        }
                        val halfWidth = rotation.sideways == (ds == DsLayout.STACKED)
                        val expectedWidth = layout.game.width * bitmap.width * if (halfWidth) 0.5f else 1f
                        val expectedHeight = layout.game.height * bitmap.height * if (halfWidth) 1f else 0.5f
                        val positions = if (ds == DsLayout.STACKED) {
                            listOf("top", "right", "bottom", "left")
                        } else {
                            listOf("left", "top", "right", "bottom")
                        }
                        val position = positions[rotation.ordinal]
                        val expectedLeft = (layout.game.left + if (position == "right") layout.game.width / 2 else 0f) * bitmap.width
                        val expectedTop = (layout.game.top + if (position == "bottom") layout.game.height / 2 else 0f) * bitmap.height
                        val pictures = File(context.getExternalFilesDir(null), "test-screens").apply { mkdirs() }
                        File(pictures, "ds-${ds.name.lowercase()}-rotation-${rotation.degrees}.png").outputStream().use { stream ->
                            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, stream)
                        }
                        assertTrue(
                            "${rotation.label}: width ${right - left + 1}, expected $expectedWidth",
                            kotlin.math.abs(right - left + 1 - expectedWidth) < 12f,
                        )
                        assertTrue(
                            "${rotation.label}: height ${bottom - top + 1}, expected $expectedHeight",
                            kotlin.math.abs(bottom - top + 1 - expectedHeight) < 12f,
                        )
                        assertTrue("${ds.name} ${rotation.label}: left $left, expected $expectedLeft", kotlin.math.abs(left - expectedLeft) < 12f)
                        assertTrue("${ds.name} ${rotation.label}: top $top, expected $expectedTop", kotlin.math.abs(top - expectedTop) < 12f)
                        bitmap.recycle()
                    }
                }
            }
        } finally {
            device.setOrientationLandscape()
        }
    }

    @Test
    fun dsSurvivesBackgroundSaveReturnAndRepeatedReset() {
        // The console interface (the pause band) is the landscape one.
        device.setOrientationLandscape()
        val dir = File(context.filesDir, "ds-lifecycle-test").apply { mkdirs() }
        val rom = File(dir, "screen.nds").apply { writeBytes(cartridge()) }
        val plan = LaunchPlan(
            "ds-lifecycle-test", "ds-lifecycle-test", "Test Nintendo DS", "nds", "melonds", rom.path,
            sha256(rom.readBytes()), File(dir, "system").apply { mkdirs() }.path,
            File(dir, "saves").apply { mkdirs() }.path, File(dir, "battery.sav").path, false,
            options = mapOf(
                "melonds_boot_directly" to "enabled",
                "melonds_jit_enable" to "enabled",
                "melonds_threaded_renderer" to "enabled",
                "melonds_screen_layout" to "Top/Bottom",
            ),
            orientation = Orientation.LANDSCAPE,
        )
        val intent = Intent(context, GameActivity::class.java).putExtra(GameActivity.EXTRA_PLAN, ApiJson.encodeToString(LaunchPlan.serializer(), plan))
        ActivityScenario.launch<GameActivity>(intent).use { scenario ->
            waitForFrames(30)
            repeat(3) { round ->
                val before = GameActivity.current?.get()?.frames?.value ?: 0
                scenario.moveToState(Lifecycle.State.CREATED)
                waitFor("background snapshot") { runBlocking { container.saveStore.find(plan.playGameId, "state", 0)?.localSha != null } }
                scenario.moveToState(Lifecycle.State.RESUMED)
                click("Reprendre")
                waitForMenuClosed()
                waitForFrames(before + 10)
                openPauseMenu()
                click("Redémarrer le jeu")
                val resetFrame = GameActivity.current?.get()?.frames?.value ?: 0
                click("Redémarrer")
                actionGone("Reprendre", 10_000)
                waitForFrames(resetFrame + 10)
                if (round == 2) {
                    val pictures = File(context.getExternalFilesDir(null), "test-screens").apply { mkdirs() }
                    File(pictures, "ds-after-background-reset.png").outputStream().use { stream ->
                        check(instrumentation.uiAutomation.takeScreenshot().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, stream))
                    }
                }
            }
            openPauseMenu()
            click("Quitter")
            click("Quitter")
            waitFor("game closed") { GameActivity.current?.get()?.isDestroyed != false }
        }
        device.unfreezeRotation()
    }

    private fun openPauseMenu() {
        device.pressKeyCode(KeyEvent.KEYCODE_MENU)
        assertTrue("Pause actions opened", (findAction("Reprendre", 5_000) != null))
        // Let the band finish sliding in, then keep a picture of the pause menu.
        SystemClock.sleep(600)
        // Two steps right with the keys: the focus shows as a white disc with its label above.
        repeat(2) { device.pressKeyCode(KeyEvent.KEYCODE_DPAD_RIGHT) }
        SystemClock.sleep(400)
        val pictures = File(context.getExternalFilesDir(null), "test-screens").apply { mkdirs() }
        device.takeScreenshot(File(pictures, "ds-pause-menu.png"))
    }

    private fun waitForMenuClosed() {
        assertTrue("Pause menu closed", actionGone("Reprendre", 5_000))
    }

    private fun click(text: String) {
        // Match an action rather than a fixed header with the same text; long settings can scroll.
        repeat(6) { attempt ->
            // Wait for the new page to appear before swiping. The menu backdrop dismisses on touch.
            var item = findAction(text, if (attempt == 0) 5_000 else 500)
            try {
                while (item != null && !item.isClickable) item = item.parent
                if (item != null) {
                    item.click()
                    device.waitForIdle()
                    return
                }
            } catch (_: androidx.test.uiautomator.StaleObjectException) {
                return@repeat
            }
            device.swipe(device.displayWidth / 4, device.displayHeight * 4 / 5, device.displayWidth / 4, device.displayHeight / 4, 20)
        }
        val pictures = File(context.getExternalFilesDir(null), "test-screens").apply { mkdirs() }
        val name = "ds-missing-${text.replace(' ', '-')}"
        device.dumpWindowHierarchy(File(pictures, "$name.xml"))
        device.takeScreenshot(File(pictures, "$name.png"))
        throw AssertionError("Missing action: $text")
    }

    /** A pause action: an icon described by its label in the landscape band, a text in the portrait card. */
    private fun findAction(label: String, timeout: Long): androidx.test.uiautomator.UiObject2? {
        val deadline = SystemClock.elapsedRealtime() + timeout
        do {
            (device.findObject(By.desc(label)) ?: device.findObject(By.text(label)))?.let { return it }
            SystemClock.sleep(100)
        } while (SystemClock.elapsedRealtime() < deadline)
        return null
    }

    private fun actionGone(label: String, timeout: Long): Boolean {
        val deadline = SystemClock.elapsedRealtime() + timeout
        do {
            if (device.findObject(By.desc(label)) == null && device.findObject(By.text(label)) == null) return true
            SystemClock.sleep(100)
        } while (SystemClock.elapsedRealtime() < deadline)
        return false
    }

    private fun waitForFrames(count: Long) = waitFor("DS frames: $count") { (GameActivity.current?.get()?.frames?.value ?: 0L) >= count }

    private fun waitFor(label: String, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 30_000
        while (SystemClock.elapsedRealtime() < deadline) {
            if (condition()) return
            SystemClock.sleep(100)
        }
        assertTrue(label, condition())
    }

    private fun cartridge(): ByteArray {
        val bytes = ByteArray(128 * 1024)
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        "RETROHUBTEST".toByteArray().copyInto(bytes)
        "####".toByteArray().copyInto(bytes, 12)
        buffer.putInt(0x20, 0x200).putInt(0x24, 0x02000000).putInt(0x28, 0x02000000).putInt(0x2c, 0x100)
        buffer.putInt(0x30, 0x400).putInt(0x34, 0x03800000).putInt(0x38, 0x03800000).putInt(0x3c, 4)
        buffer.putInt(0x80, bytes.size).putInt(0x84, 0x200)
        // ARM9: enable VRAM A, select framebuffer display, fill the top screen green, then idle.
        val arm9 = longArrayOf(
            0xE59F002C, 0xE3A01080, 0xE5C01000, 0xE59F0024, 0xE3A01802, 0xE5801000,
            0xE59F001C, 0xE59F101C, 0xE59F201C, 0xE4801004, 0xE2522001, 0x1AFFFFFC, 0xEAFFFFFE,
            0x04000240, 0x04000000, 0x06800000, 0x03E003E0, 24576,
        )
        arm9.forEachIndexed { index, word -> buffer.putInt(0x200 + index * 4, word.toInt()) }
        buffer.putInt(0x400, 0xEAFFFFFE.toInt())
        var crc = 0xFFFF
        for (index in 0 until 0x15e) {
            crc = crc xor (bytes[index].toInt() and 255)
            repeat(8) { crc = if (crc and 1 != 0) (crc ushr 1) xor 0xA001 else crc ushr 1 }
        }
        buffer.putShort(0x15e, crc.toShort())
        return bytes
    }
}
