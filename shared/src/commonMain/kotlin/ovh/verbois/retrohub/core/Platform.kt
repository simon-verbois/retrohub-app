package ovh.verbois.retrohub.core

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import okio.FileSystem
import okio.Path
import ovh.verbois.retrohub.game.LaunchPlan

/** The device token, encrypted by the platform (Android Keystore, iOS Keychain). */
interface TokenVault {
    fun read(): String?

    fun write(token: String)

    fun clear()
}

/** The default for platforms that cannot override the interface language. */
private val NoInterfaceLanguage: StateFlow<InterfaceLanguage?> = MutableStateFlow(null)

enum class DeviceClass { MODEST, CAPABLE, POWERFUL }

data class BatteryLevel(val percent: Int, val charging: Boolean = false)

data class ControllerBattery(val name: String, val level: BatteryLevel)

data class PowerStatus(val phone: BatteryLevel? = null, val controllers: List<ControllerBattery> = emptyList())

/** What happens to an update APK handed to the system installer. */
enum class UpdateInstall { STARTED, NEEDS_PERMISSION, FAILED }

/** The menu navigation sounds: focus move, confirm, back, and next / previous tab. */
enum class NavSound { Move, Confirm, Back, TabNext, TabPrev }

/** What each platform provides to the shared code. */
interface Platform {
    /** "android" or "ios", sent to the server with the device name. */
    val name: String
    val appVersion: String
    val defaultDeviceName: String
    val fs: FileSystem

    /** The application's internal storage: ROMs, BIOS files, saves. */
    val filesDir: Path
    val tokenVault: TokenVault
    val online: StateFlow<Boolean>
    val gamepadConnected: StateFlow<Boolean>
    val deviceClass: DeviceClass
    val canScanQrCode: Boolean get() = false

    /**
     * The language the player chose for the interface, or null to follow the system language. The platform
     * remembers the choice and applies it as the per-app language (Android 13+ lists it in the system settings).
     */
    val interfaceLanguage: StateFlow<InterfaceLanguage?> get() = NoInterfaceLanguage

    /** Chooses the interface language (null = follow the system); the platform recreates its screens. */
    fun setInterfaceLanguage(language: InterfaceLanguage?) = Unit

    /** Read a QR code locally. Null means that the user dismissed the camera. */
    suspend fun scanQrCode(): String? = null

    /** The system asks to remove animations (accessibility). */
    val reducedMotion: Boolean

    /** Starts the background synchronization (as soon as the network is there). */
    fun scheduleSync(delaySeconds: Long = 0)

    /** Libretro cores present in the application. */
    fun availableCores(): Set<String>

    fun coreBuild(core: String): String? = null

    fun launchGame(plan: LaunchPlan)

    fun freeBytes(): Long

    /** The current network is metered (mobile data). */
    fun meteredNetwork(): Boolean

    fun openUrl(url: String)

    fun vibrate(milliseconds: Long = 12)

    /** A game's vibration (rumble), strength from 0 to 1. */
    fun rumble(strength: Float)

    /** Periodic background synchronization; 0 hours = disabled. */
    fun schedulePeriodicSync(hours: Int)

    /** System notification (save conflict, finished download). */
    fun notify(id: Int, title: String, text: String)

    /** A download that continues with the application closed, with its progress notification. */
    fun startBackgroundDownload(playGameId: String, title: String)

    /** The games folder on the SD card, if there is one. */
    fun sdCardRoot(): Path?

    /** A short navigation sound in the menus. */
    fun playSound(sound: NavSound)

    fun batteryLow(): Boolean

    /** Only batteries and levels actually reported by the operating system. */
    fun powerStatus(): PowerStatus = PowerStatus()

    /** Refresh hints for device connections and changes; foreground polling remains a fallback. */
    val powerStatusChanges: Flow<Unit> get() = emptyFlow()

    /** Shares a report (application log and state) to report a problem. */
    fun shareLogs(summary: String)

    val reportCapture: ovh.verbois.retrohub.diagnostics.ReportCapture? get() = null

    fun scheduleReports() = Unit

    /** Only the build published on GitHub updates itself (Android, see docs/releasing.md). */
    val githubUpdates: Boolean get() = false

    /** The folder where the update APK is downloaded, shared with the system installer. */
    fun updateFolder(): Path? = null

    /** Opens the system installer on the downloaded APK. */
    fun installUpdate(apk: Path): UpdateInstall = UpdateInstall.FAILED
}
