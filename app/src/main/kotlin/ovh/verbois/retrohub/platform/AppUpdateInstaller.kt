package ovh.verbois.retrohub.platform

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import ovh.verbois.retrohub.core.UpdateInstall
import java.io.File

/**
 * Hands an APK that the app downloaded itself to the system package installer. Only the GitHub build
 * declares the install permission and the file provider (src/githubUpdates), so nothing here is
 * reachable in any other build.
 */
internal object AppUpdateInstaller {
    private const val TAG = "RetroHubUpdate"

    /** The folder the file provider shares (res/xml/update_file_paths.xml). */
    fun folder(context: Context): File = File(context.cacheDir, "updates")

    /** Never throws: a missing installer, a refused URI or a SecurityException is a [UpdateInstall.FAILED] the player can retry. */
    fun install(context: Context, apk: File): UpdateInstall = try {
        start(context, apk)
    } catch (error: Exception) {
        // Only the exception type and message: the cause is otherwise invisible to the player and to us.
        Log.w(TAG, "The update installer could not start", error)
        UpdateInstall.FAILED
    }

    private fun start(context: Context, apk: File): UpdateInstall {
        val file = apk.canonicalFile
        if (file.parentFile != folder(context).canonicalFile || !file.name.endsWith(".apk") || !file.isFile) return UpdateInstall.FAILED
        // A development build (another package) must never replace the installed app.
        @Suppress("DEPRECATION")
        val archive = context.packageManager.getPackageArchiveInfo(file.path, 0)
        if (archive?.packageName != context.packageName) return UpdateInstall.FAILED
        if (!context.packageManager.canRequestPackageInstalls()) {
            // The system screen comes back to the app once the player has chosen. Android may restart
            // the app when the permission changes; the downloaded file is then offered again.
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return UpdateInstall.NEEDS_PERMISSION
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                clipData = ClipData.newRawUri(file.name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
        return UpdateInstall.STARTED
    }
}
