package ovh.verbois.retrohub.diagnostics

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.view.Display
import ovh.verbois.retrohub.BuildConfig
import ovh.verbois.retrohub.game.LaunchPlan
import java.io.File
import java.util.Locale

/**
 * The facts a bug report needs that the server's strict diagnostic cannot carry: the phone, its audio and
 * display, the game's settings, and how the phone is doing while it plays. Nothing personal: no title, name,
 * path, address or account; the redaction of [sanitizeLog] still runs over everything.
 */
internal object ReportEnvironment {
    /** What does not change during a game: app, phone, audio and display, then the game and its settings. */
    fun describe(context: Context, plan: LaunchPlan, coreBuild: String?): String = buildString {
        appendLine("app: ${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE}), ${if (BuildConfig.DEBUG) "debug" else "release"} build")
        appendLine(device(context))
        appendLine(display(context))
        appendLine(audio(context))
        appendLine("game: console=${plan.console}, core=${plan.core}, core_build=${coreBuild?.take(12) ?: "unknown"}, ${rom(plan)}")
        appendLine(
            "settings: graphics=${plan.graphics.name.lowercase()}, shader=${plan.shader.name.lowercase()}, " +
                "low_latency_audio=${plan.lowLatencyAudio}, audio=${plan.audio}, fast_forward=${plan.fastForwardSpeed}x, " +
                "mute_fast_forward=${plan.muteFastForward}, rumble=${plan.rumble}, integer_scale=${plan.integerScale}",
        )
        if (plan.options.isNotEmpty()) {
            appendLine("core options: " + plan.options.entries.sortedBy { it.key }.joinToString(", ") { "${it.key}=${it.value}" }.take(1_500))
        }
    }.trimEnd()

    /** How the phone is doing right now. Cheap: called every ten seconds while a game runs. */
    fun state(context: Context): String {
        val thermal = if (Build.VERSION.SDK_INT >= 29) {
            when (context.getSystemService(PowerManager::class.java).currentThermalStatus) {
                PowerManager.THERMAL_STATUS_NONE -> "none"
                PowerManager.THERMAL_STATUS_LIGHT -> "light"
                PowerManager.THERMAL_STATUS_MODERATE -> "moderate"
                PowerManager.THERMAL_STATUS_SEVERE -> "severe"
                PowerManager.THERMAL_STATUS_CRITICAL -> "critical"
                PowerManager.THERMAL_STATUS_EMERGENCY -> "emergency"
                PowerManager.THERMAL_STATUS_SHUTDOWN -> "shutdown"
                else -> "unknown"
            }
        } else {
            "unknown"
        }
        val battery = context.getSystemService(BatteryManager::class.java)
        val level = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val memory = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        val saver = context.getSystemService(PowerManager::class.java).isPowerSaveMode
        return "thermal=$thermal, battery=${if (level in 0..100) "$level%" else "unknown"}, charging=${yesNo(battery.isCharging)}, " +
            "power_saver=${yesNo(saver)}, free_ram_mb=${memory.availMem shr 20}, low_memory=${yesNo(memory.lowMemory)}"
    }

    private fun device(context: Context): String {
        val memory = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        val soc = if (Build.VERSION.SDK_INT >=
            31
        ) {
            listOf(Build.SOC_MANUFACTURER, Build.SOC_MODEL).filter { it.isNotBlank() && it != "unknown" }
        } else {
            emptyList()
        }
        val abi = if (android.os.Process.is64Bit()) Build.SUPPORTED_64_BIT_ABIS.first() else Build.SUPPORTED_32_BIT_ABIS.first()
        return "device: ${Build.MANUFACTURER} ${Build.MODEL}" +
            (if (soc.isNotEmpty()) " (${soc.joinToString(" ")})" else "") +
            ", Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), $abi, ${Runtime.getRuntime().availableProcessors()} cores, " +
            String.format(Locale.ROOT, "%.1f", memory.totalMem / 1_073_741_824.0) + " GB RAM"
    }

    private fun display(context: Context): String {
        val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY) ?: return "display: unknown"
        val rates = display.supportedModes.map { Math.round(it.refreshRate) }.distinct().sorted()
        return "display: ${Math.round(display.refreshRate)} Hz (modes ${rates.joinToString(",")})"
    }

    /** `AudioDeviceInfo.TYPE_REMOTE_SUBMIX`, whose constant only exists from API 31 although the output is older. */
    private const val TYPE_REMOTE_SUBMIX = 25

    private fun audio(context: Context): String {
        val manager = context.getSystemService(AudioManager::class.java)
        // The telephony and remote-submix outputs are always there and say nothing about the sound the player hears.
        val outputs = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .filter { it.type != AudioDeviceInfo.TYPE_TELEPHONY && it.type != TYPE_REMOTE_SUBMIX }
            .map { outputName(it.type) }.distinct().sorted()
        val packages = context.packageManager
        return "audio: outputs=${outputs.joinToString(",").ifEmpty {
            "none"
        }}, native_rate=${manager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)}, " +
            "frames_per_buffer=${manager.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)}, " +
            "low_latency=${yesNo(packages.hasSystemFeature(PackageManager.FEATURE_AUDIO_LOW_LATENCY))}, " +
            "pro=${yesNo(packages.hasSystemFeature(PackageManager.FEATURE_AUDIO_PRO))}"
    }

    private fun rom(plan: LaunchPlan): String {
        val file = File(plan.romPath)
        val extension = file.extension.lowercase().ifEmpty { "none" }
        val size = if (file.isFile) String.format(Locale.ROOT, "%.1f MB", file.length() / 1_048_576.0) else "unknown size"
        return "content=.$extension $size"
    }

    /** Output kinds only: never a device name or address. Bluetooth is the one to look for (it adds a lot of delay). */
    private fun outputName(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "speaker"

        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "earpiece"

        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "wired"

        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "bluetooth_a2dp"

        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "bluetooth_sco"

        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY -> "usb"

        AudioDeviceInfo.TYPE_HDMI -> "hdmi"

        else -> if (Build.VERSION.SDK_INT >= 31 &&
            (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
        ) {
            "bluetooth_le"
        } else {
            "other_$type"
        }
    }

    private fun yesNo(value: Boolean) = if (value) "yes" else "no"
}
