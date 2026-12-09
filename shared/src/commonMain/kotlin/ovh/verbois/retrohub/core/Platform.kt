package ovh.verbois.retrohub.core

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import okio.FileSystem
import okio.Path
import ovh.verbois.retrohub.game.LaunchPlan

/** Le jeton de l’appareil, chiffré par la plateforme (Keystore Android, Trousseau iOS). */
interface TokenVault {
    fun read(): String?

    fun write(token: String)

    fun clear()
}

enum class DeviceClass { MODEST, CAPABLE, POWERFUL }

data class BatteryLevel(val percent: Int, val charging: Boolean = false)

data class ControllerBattery(val name: String, val level: BatteryLevel)

data class PowerStatus(val phone: BatteryLevel? = null, val controllers: List<ControllerBattery> = emptyList())

/** Ce que devient un APK de mise à jour confié à l’installateur du système. */
enum class UpdateInstall { STARTED, NEEDS_PERMISSION, FAILED }

/** Ce que chaque plateforme fournit au code partagé. */
interface Platform {
    /** « android » ou « ios », envoyé au serveur avec le nom de l’appareil. */
    val name: String
    val appVersion: String
    val defaultDeviceName: String
    val fs: FileSystem

    /** Stockage interne de l’application : ROM, BIOS, sauvegardes. */
    val filesDir: Path
    val tokenVault: TokenVault
    val online: StateFlow<Boolean>
    val gamepadConnected: StateFlow<Boolean>
    val deviceClass: DeviceClass
    val canScanQrCode: Boolean get() = false

    /** Read a QR code locally. Null means that the user dismissed the camera. */
    suspend fun scanQrCode(): String? = null

    /** Le système demande de supprimer les animations (accessibilité). */
    val reducedMotion: Boolean

    /** Lance la synchronisation en tâche de fond (dès que le réseau est là). */
    fun scheduleSync(delaySeconds: Long = 0)

    /** Cœurs libretro présents dans l’application. */
    fun availableCores(): Set<String>

    fun coreBuild(core: String): String? = null

    fun launchGame(plan: LaunchPlan)

    fun freeBytes(): Long

    /** Le réseau actuel est facturé à l’usage (données mobiles). */
    fun meteredNetwork(): Boolean

    fun openUrl(url: String)

    fun vibrate(milliseconds: Long = 12)

    /** Vibration d’un jeu (rumble), intensité de 0 à 1. */
    fun rumble(strength: Float)

    /** Synchronisation périodique en arrière-plan ; 0 heure = désactivée. */
    fun schedulePeriodicSync(hours: Int)

    /** Notification système (conflit de sauvegarde, téléchargement terminé). */
    fun notify(id: Int, title: String, text: String)

    /** Téléchargement qui continue application fermée, avec sa notification de progression. */
    fun startBackgroundDownload(playGameId: String, title: String)

    /** Dossier des jeux sur la carte SD, s’il y en a une. */
    fun sdCardRoot(): Path?

    /** Petit son de navigation dans les menus. */
    fun playClick()

    fun batteryLow(): Boolean

    /** Only batteries and levels actually reported by the operating system. */
    fun powerStatus(): PowerStatus = PowerStatus()

    /** Refresh hints for device connections and changes; foreground polling remains a fallback. */
    val powerStatusChanges: Flow<Unit> get() = emptyFlow()

    /** Partage d’un rapport (journal de l’application et état) pour signaler un problème. */
    fun shareLogs(summary: String)

    val reportCapture: ovh.verbois.retrohub.diagnostics.ReportCapture? get() = null

    fun scheduleReports() = Unit

    /** Seule la version publiée sur GitHub se met à jour toute seule (Android, voir docs/releasing.md). */
    val githubUpdates: Boolean get() = false

    /** Dossier où l’APK de mise à jour est téléchargé, partagé avec l’installateur du système. */
    fun updateFolder(): Path? = null

    /** Ouvre l’installateur du système sur l’APK téléchargé. */
    fun installUpdate(apk: Path): UpdateInstall = UpdateInstall.FAILED
}
