package ovh.verbois.retrohub.platform

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.hardware.input.InputManager
import android.media.AudioAttributes
import android.media.SoundPool
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.InputDevice
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toOkioPath
import okio.Path.Companion.toPath
import org.jetbrains.compose.resources.getString
import ovh.verbois.retrohub.BuildConfig
import ovh.verbois.retrohub.R
import ovh.verbois.retrohub.api.ApiJson
import ovh.verbois.retrohub.core.BatteryLevel
import ovh.verbois.retrohub.core.ControllerBattery
import ovh.verbois.retrohub.core.DeviceClass
import ovh.verbois.retrohub.core.InterfaceLanguage
import ovh.verbois.retrohub.core.NavSound
import ovh.verbois.retrohub.core.Platform
import ovh.verbois.retrohub.core.PowerStatus
import ovh.verbois.retrohub.core.TokenVault
import ovh.verbois.retrohub.core.UpdateInstall
import ovh.verbois.retrohub.core.sha256
import ovh.verbois.retrohub.game.GameActivity
import ovh.verbois.retrohub.game.LaunchPlan
import ovh.verbois.retrohub.resources.Res
import ovh.verbois.retrohub.resources.platform_share_chooser
import ovh.verbois.retrohub.resources.platform_share_failed
import ovh.verbois.retrohub.resources.platform_share_subject
import ovh.verbois.retrohub.work.DownloadWorker
import ovh.verbois.retrohub.work.SyncWorker
import java.io.File

class AndroidPlatform(private val context: Context) : Platform {
    override val reportCapture = ovh.verbois.retrohub.diagnostics.AndroidReports(context)

    override fun scheduleReports() = ovh.verbois.retrohub.diagnostics.ReportWorker.enqueue(context)
    internal var qrScanner: (suspend () -> String?)? = null
    override val canScanQrCode: Boolean get() = qrScanner != null &&
        context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_CAMERA_ANY)
    override suspend fun scanQrCode(): String? = qrScanner?.invoke()
    private val interfaceLocale = InterfaceLocale(context)
    private val interfaceLanguageState = MutableStateFlow(interfaceLocale.current())
    override val interfaceLanguage: StateFlow<InterfaceLanguage?> = interfaceLanguageState

    /** Set by the main activity: recreates it so that every string is read again in the new language. */
    internal var recreateUi: (() -> Unit)? = null

    override fun setInterfaceLanguage(language: InterfaceLanguage?) {
        if (language == interfaceLanguageState.value) return
        interfaceLocale.set(language)
        interfaceLanguageState.value = language
        // Android 13+ recreates the activities itself; before that, the main activity does it.
        if (Build.VERSION.SDK_INT < 33) recreateUi?.invoke()
    }

    /** Re-reads the language, which the system settings can change while the app is closed (Android 13+). */
    fun refreshInterfaceLanguage() {
        interfaceLanguageState.value = interfaceLocale.current()
    }

    override val name = "android"
    override val appVersion: String = BuildConfig.VERSION_NAME
    override val defaultDeviceName: String =
        (
            if (Build.MODEL.startsWith(Build.MANUFACTURER, ignoreCase = true)) {
                Build.MODEL
            } else {
                "${Build.MANUFACTURER.replaceFirstChar {
                    it.uppercase()
                }} ${Build.MODEL}"
            }
            ).take(80)
    override val fs: FileSystem = FileSystem.SYSTEM
    override val filesDir: Path = context.filesDir.toOkioPath()
    override val tokenVault: TokenVault = KeystoreTokenVault(context)

    private val onlineState = MutableStateFlow(isOnline())
    override val online: StateFlow<Boolean> = onlineState
    private val inputHandler = Handler(Looper.getMainLooper())
    private val gamepadState = MutableStateFlow(hasGamepad())
    override val gamepadConnected: StateFlow<Boolean> = gamepadState
    private val powerChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val powerStatusChanges: SharedFlow<Unit> = powerChanges

    override val deviceClass: DeviceClass by lazy {
        val memory = ActivityManager.MemoryInfo().also { (context.getSystemService(ActivityManager::class.java)).getMemoryInfo(it) }
        val gigabytes = memory.totalMem / (1024.0 * 1024 * 1024)
        val cores = Runtime.getRuntime().availableProcessors()
        when {
            gigabytes >= 7.5 && cores >= 8 -> DeviceClass.POWERFUL
            gigabytes >= 3.5 -> DeviceClass.CAPABLE
            else -> DeviceClass.MODEST
        }
    }

    override val reducedMotion: Boolean
        get() = android.provider.Settings.Global.getFloat(
            context.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) ==
            0f

    init {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        connectivity.registerNetworkCallback(
            NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(),
            // All usable networks are tracked: right after onLost, activeNetwork may
            // still point at the lost network, which would make the app believe it is online.
            object : ConnectivityManager.NetworkCallback() {
                private val networks = java.util.concurrent.ConcurrentHashMap.newKeySet<Network>()

                override fun onAvailable(network: Network) {
                    networks += network
                    onlineState.value = true
                }

                override fun onLost(network: Network) {
                    networks -= network
                    onlineState.value = networks.isNotEmpty()
                }

                override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                    if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                        networks += network
                    } else {
                        networks -=
                            network
                    }
                    onlineState.value = networks.isNotEmpty()
                }
            },
        )
        context.getSystemService(InputManager::class.java).registerInputDeviceListener(
            object : InputManager.InputDeviceListener {
                override fun onInputDeviceAdded(deviceId: Int) {
                    refreshControllers()
                }

                override fun onInputDeviceRemoved(deviceId: Int) {
                    refreshControllers()
                }

                override fun onInputDeviceChanged(deviceId: Int) {
                    refreshControllers()
                }
            },
            inputHandler,
        )
        // Close the gap between the initial snapshot and listener registration.
        refreshControllers()
    }

    private fun isOnline(): Boolean {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val capabilities = connectivity.getNetworkCapabilities(connectivity.activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** Reconcile on foreground entry too, including devices paired while the app was suspended. */
    fun refreshControllers() {
        gamepadState.value = hasGamepad()
        powerChanges.tryEmit(Unit)
    }

    private fun isGamepad(device: InputDevice): Boolean = !device.isVirtual &&
        (device.supportsSource(InputDevice.SOURCE_GAMEPAD) || device.supportsSource(InputDevice.SOURCE_JOYSTICK))

    private fun hasGamepad(): Boolean = InputDevice.getDeviceIds().any { id -> InputDevice.getDevice(id)?.let(::isGamepad) == true }

    override fun scheduleSync(delaySeconds: Long) {
        SyncWorker.enqueue(context, delaySeconds)
    }

    override fun availableCores(): Set<String> {
        val dir = File(context.applicationInfo.nativeLibraryDir)
        return dir.list().orEmpty().mapNotNull { CORE_FILE.matchEntire(it)?.groupValues?.get(1) }.toSet()
    }

    override fun coreBuild(core: String): String? = runCatching { fs.sha256(corePath(core).toPath()) }.getOrNull()

    fun corePath(core: String): String = File(context.applicationInfo.nativeLibraryDir, "lib${core}_libretro_android.so").absolutePath

    override fun launchGame(plan: LaunchPlan) {
        context.startActivity(
            Intent(context, GameActivity::class.java)
                .putExtra(GameActivity.EXTRA_PLAN, ApiJson.encodeToString(LaunchPlan.serializer(), plan))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    override fun meteredNetwork(): Boolean = context.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered

    override fun freeBytes(): Long = StatFs(context.filesDir.absolutePath).availableBytes

    override val githubUpdates: Boolean = BuildConfig.GITHUB_UPDATES

    override fun updateFolder(): Path? = AppUpdateInstaller.folder(context).takeIf { githubUpdates }?.toOkioPath()

    override fun installUpdate(apk: Path): UpdateInstall = if (githubUpdates) {
        AppUpdateInstaller.install(context, apk.toFile())
    } else {
        UpdateInstall.FAILED
    }

    override fun openUrl(url: String) {
        context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun vibrate(milliseconds: Long) {
        val vibrator =
            if (Build.VERSION.SDK_INT >= 31) {
                context.getSystemService(VibratorManager::class.java).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Vibrator::class.java)
            }
        if (vibrator?.hasVibrator() == true) {
            vibrator.vibrate(VibrationEffect.createOneShot(milliseconds, 80))
        }
    }

    override fun rumble(strength: Float) {
        val vibrator = vibrator() ?: return
        if (strength <= 0.01f) {
            vibrator.cancel()
            return
        }
        if (vibrator.hasVibrator()) vibrator.vibrate(VibrationEffect.createOneShot(80, (strength * 255).toInt().coerceIn(1, 255)))
    }

    override fun schedulePeriodicSync(hours: Int) = SyncWorker.schedulePeriodic(context, hours)

    override fun notify(id: Int, title: String, text: String) = Notifications.show(context, id, title, text, Notifications.CHANNEL_SYNC)

    override fun startBackgroundDownload(playGameId: String, title: String) = DownloadWorker.enqueue(context, playGameId, title)

    fun cancelBackgroundDownload(playGameId: String) = DownloadWorker.cancel(context, playGameId)

    override fun sdCardRoot(): Path? = context.getExternalFilesDirs(null).drop(1).firstOrNull {
        it != null &&
            android.os.Environment.getExternalStorageState(it) == android.os.Environment.MEDIA_MOUNTED
    }?.toOkioPath()

    // Own sounds, not the system click: that one follows the "touch sounds" setting (often off) and is
    // too faint to hear. They follow the media volume, like the games, and never take the audio focus.
    private val navSounds: SoundPool = SoundPool.Builder()
        .setMaxStreams(4)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        ).build()
    private val navSoundIds: Map<NavSound, Int> = mapOf(
        NavSound.Move to R.raw.nav_move,
        NavSound.Confirm to R.raw.nav_confirm,
        NavSound.Back to R.raw.nav_back,
        NavSound.TabNext to R.raw.nav_tab_next,
        NavSound.TabPrev to R.raw.nav_tab_prev,
    ).mapValues { (_, resource) -> navSounds.load(context, resource, 1) }
    private val navSoundVolume = mapOf(
        NavSound.Move to 0.6f,
        NavSound.Confirm to 0.9f,
        NavSound.Back to 0.8f,
        NavSound.TabNext to 0.8f,
        NavSound.TabPrev to 0.8f,
    )

    override fun playSound(sound: NavSound) {
        val id = navSoundIds[sound] ?: return
        val volume = navSoundVolume[sound] ?: 1f
        // Returns 0 while the file is still loading: the first sound after launch may be skipped.
        navSounds.play(id, volume, volume, if (sound == NavSound.Move) 0 else 1, 0, 1f)
    }

    override fun batteryLow(): Boolean {
        val battery = context.getSystemService(android.os.BatteryManager::class.java)
        val level = battery.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return level in 0..20 && !battery.isCharging
    }

    override fun powerStatus(): PowerStatus {
        val devices = InputDevice.getDeviceIds().toList().mapNotNull { InputDevice.getDevice(it) }.filter(::isGamepad)
        // Foreground polling also repairs a missed or delayed device notification.
        inputHandler.post { gamepadState.value = hasGamepad() }
        val battery = context.getSystemService(android.os.BatteryManager::class.java)
        val phone = battery.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
            .takeIf { it in 0..100 }?.let { BatteryLevel(it, battery.isCharging) }
        val controllers = if (Build.VERSION.SDK_INT >= 31) {
            devices.mapNotNull { device ->
                val state = runCatching { device.batteryState }.getOrNull() ?: return@mapNotNull null
                val capacity = state.capacity
                if (!state.isPresent || !capacity.isFinite() || capacity !in 0f..1f) return@mapNotNull null
                ControllerBattery(
                    device.name,
                    BatteryLevel(
                        kotlin.math.round(capacity * 100).toInt(),
                        state.status == android.hardware.BatteryState.STATUS_CHARGING,
                    ),
                )
            }
        } else {
            emptyList()
        }
        return PowerStatus(phone, controllers)
    }

    override fun shareLogs(summary: String) {
        val application = context.applicationContext as ovh.verbois.retrohub.RetroHubApp
        application.container.scope.launch(Dispatchers.IO) {
            try {
                val dir = File(context.cacheDir, "reports").apply { mkdirs() }
                val file = File(dir, "retrohub-report.txt")
                file.writeText(summary)
                val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".reports", file)
                val send = Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .putExtra(Intent.EXTRA_SUBJECT, getString(Res.string.platform_share_subject, BuildConfig.VERSION_NAME))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                val chooser = getString(Res.string.platform_share_chooser)
                withContext(Dispatchers.Main) {
                    context.startActivity(Intent.createChooser(send, chooser).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                val failed = getString(Res.string.platform_share_failed)
                withContext(Dispatchers.Main) {
                    android.widget.Toast.makeText(
                        context,
                        failed,
                        android.widget.Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }
    }

    private fun vibrator(): Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
        context.getSystemService(VibratorManager::class.java).defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Vibrator::class.java)
    }

    private companion object {
        val CORE_FILE = Regex("lib(.+)_libretro_android\\.so")
    }
}
