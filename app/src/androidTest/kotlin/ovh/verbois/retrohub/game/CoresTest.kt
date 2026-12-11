package ovh.verbois.retrohub.game

import android.content.Intent
import android.os.Build
import android.view.KeyEvent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import ovh.verbois.retrohub.api.ApiJson
import ovh.verbois.retrohub.core.DeviceClass
import ovh.verbois.retrohub.core.sha256
import ovh.verbois.retrohub.e2e.Backend
import ovh.verbois.retrohub.emulation.AppSettings
import ovh.verbois.retrohub.emulation.Consoles
import ovh.verbois.retrohub.emulation.CoreOptions
import ovh.verbois.retrohub.emulation.Orientation
import ovh.verbois.retrohub.emulation.Region
import ovh.verbois.retrohub.emulation.RenderPreset
import java.io.File

/**
 * Chaque cœur de chaque console est embarqué, pour la bonne architecture, et ses dépendances se
 * résolvent sur l’appareil. LibretroDroid ouvre les cœurs avec dlopen ; System.load n’est utilisé
 * ici que pour les cœurs sans JNI_OnLoad (celui de Dolphin attend la classe Java de l’application
 * Dolphin officielle, qui n’est jamais appelée par dlopen).
 */
@RunWith(AndroidJUnit4::class)
class CoresTest {
    @Test
    fun nesOffersTheCuratedPictureChoicesWithARealCore() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val device = UiDevice.getInstance(instrumentation)
        val dir = File(context.cacheDir, "nes-picture-test").apply { mkdirs() }
        val rom = File(dir, "picture.nes").apply { writeBytes(Backend.nesRom()) }
        val settings = AppSettings(gameRegion = Region.EUROPE).withConsole("nes") { it.copy(renderPreset = RenderPreset.HIGH_DEFINITION) }
        val spec = requireNotNull(Consoles["nes"])
        val core = spec.cores.first()
        val plan = LaunchPlan(
            gameId = "nes-picture", playGameId = "nes-picture", title = "Test NES", console = spec.id, core = core,
            romPath = rom.path, romSha = sha256(rom.readBytes()),
            systemDir = dir.path, savesDir = dir.path, sramPath = File(dir, "picture.sav").path, loadSram = false,
            options = CoreOptions.build(spec, core, settings, DeviceClass.CAPABLE, false),
            shader = CoreOptions.shader(spec, settings, core),
            orientation = Orientation.LANDSCAPE,
        )
        val intent = Intent(context, GameActivity::class.java).putExtra(GameActivity.EXTRA_PLAN, ApiJson.encodeToString(LaunchPlan.serializer(), plan))
        ActivityScenario.launch<GameActivity>(intent).use {
            assertTrue(device.wait(Until.hasObject(By.desc("Menu du jeu")), 15_000))
            device.pressKeyCode(KeyEvent.KEYCODE_MENU)
            checkNotNull(device.wait(Until.findObject(By.desc("Image et écrans")), 5_000) ?: device.findObject(By.text("Image et écrans"))).click()
            checkNotNull(device.wait(Until.findObject(By.text("Palette de couleurs")), 5_000)).click()
            assertTrue(device.wait(Until.hasObject(By.text("Couleurs douces")), 5_000))
            assertTrue(device.hasObject(By.text("Par défaut")))
        }
    }

    @Test
    fun everyCoreIsPackagedForThisAbiAndLoads() {
        val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.applicationInfo.nativeLibraryDir)
        val machine = if (Build.SUPPORTED_ABIS.first() == "x86_64") 0x3E else 0xB7
        val failures = mutableListOf<String>()
        for (core in Consoles.coresForAbi(Build.SUPPORTED_ABIS.first()).sorted()) {
            val file = File(dir, "lib${core}_libretro_android.so")
            if (!file.exists()) {
                failures += "$core absent"
                continue
            }
            val bytes = file.readBytes()
            val elf = bytes.size > 20 && bytes[0] == 0x7F.toByte() && String(bytes, 1, 3) == "ELF"
            val arch = (bytes[18].toInt() and 0xFF) or ((bytes[19].toInt() and 0xFF) shl 8)
            if (!elf || arch != machine) {
                failures += "$core : architecture $arch au lieu de $machine"
                continue
            }
            if (String(bytes, Charsets.ISO_8859_1).contains("JNI_OnLoad")) continue
            runCatching { System.load(file.absolutePath) }.onFailure { failures += "$core : ${it.message}" }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }
}
