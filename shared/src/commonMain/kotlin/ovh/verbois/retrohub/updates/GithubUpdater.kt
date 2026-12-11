package ovh.verbois.retrohub.updates

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import okio.FileSystem
import okio.Path
import okio.buffer
import okio.use
import ovh.verbois.retrohub.api.copy
import ovh.verbois.retrohub.core.sha256

/** Android’s version code for a calendar version (`YYYY.W.N`), the same number the Gradle build computes. Null for anything else. */
fun versionCode(version: String): Long? {
    val match = Regex("(20[0-9]{2})\\.([1-9]|[1-4][0-9]|5[0-3])\\.([1-9][0-9]{0,3})").matchEntire(version.trim()) ?: return null
    val (year, week, number) = match.groupValues.drop(1).map(String::toLong)
    return year * 1_000_000 + week * 10_000 + number
}

/** A failed check or download; never carries a server response. */
class UpdateException(val kind: Kind) : Exception(kind.name) {
    enum class Kind { NETWORK, VERIFY }
}

/** A published release that can be installed. */
data class AppRelease(
    val version: String,
    val notes: String,
    val apkName: String,
    val apkUrl: String,
    val size: Long,
    /** Hash published by GitHub for the APK, when it gives one. */
    val sha256: String? = null,
    /** `SHA256SUMS` published next to the APK, used when GitHub gives no hash. */
    val checksumsUrl: String? = null,
) {
    val code: Long get() = requireNotNull(versionCode(version))
}

/**
 * Looks for a newer release on the project’s public GitHub page and downloads it. Nothing about the
 * player or their server is sent (the request a browser would make), and the RetroHub token is never
 * attached: this client is separate from the API one. Only the build published on GitHub uses it.
 */
class GithubUpdater(
    private val http: HttpClient,
    private val fs: FileSystem,
    private val repository: String = "simon-verbois/retrohub-app",
    private val apiBase: String = "https://api.github.com",
    private val downloadBase: String = "https://github.com",
) {
    /** The newest published release, or null when there is none to install. */
    suspend fun latest(): AppRelease? {
        val response = try {
            http.get("$apiBase/repos/$repository/releases/latest") {
                header(HttpHeaders.Accept, "application/vnd.github+json")
                header(HttpHeaders.UserAgent, "RetroHub")
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            throw UpdateException(UpdateException.Kind.NETWORK)
        }
        // No release yet: GitHub answers 404, which is not a failure.
        if (response.status.value == 404) return null
        if (!response.status.isSuccess()) throw UpdateException(UpdateException.Kind.NETWORK)
        val json = try {
            Json.parseToJsonElement(response.bodyAsText()) as? JsonObject
        } catch (_: Exception) {
            null
        }
        return json?.let(::parse)
    }

    /** Reads a GitHub release; null unless it is a final one with a usable APK. */
    fun parse(json: JsonObject): AppRelease? {
        if ((json["draft"] as? JsonPrimitive)?.booleanOrNull == true || (json["prerelease"] as? JsonPrimitive)?.booleanOrNull == true) return null
        val tag = (json["tag_name"] as? JsonPrimitive)?.contentOrNull ?: return null
        if (versionCode(tag) == null) return null
        val prefix = "$downloadBase/$repository/releases/download/$tag/"
        val assets = json["assets"] as? JsonArray ?: return null
        var apk: JsonObject? = null
        var sums: String? = null
        for (asset in assets) {
            val item = asset as? JsonObject ?: continue
            val name = (item["name"] as? JsonPrimitive)?.contentOrNull ?: continue
            val url = (item["browser_download_url"] as? JsonPrimitive)?.contentOrNull ?: continue
            // Only files published under this repository’s own release are used.
            if (!url.startsWith(prefix)) continue
            if (name == "SHA256SUMS") sums = url
            if (APK.matches(name)) apk = item
        }
        val file = apk ?: return null
        val digest = (file["digest"] as? JsonPrimitive)?.contentOrNull
        return AppRelease(
            version = tag,
            notes = (json["body"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty(),
            apkName = (file["name"] as JsonPrimitive).content,
            apkUrl = (file["browser_download_url"] as JsonPrimitive).content,
            size = (file["size"] as? JsonPrimitive)?.longOrNull ?: 0,
            sha256 = digest?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")?.lowercase(),
            checksumsUrl = sums,
        )
    }

    /** Hashes read from the checksums file, kept so an offline retry can still verify a downloaded file. */
    private val knownHashes = mutableMapOf<String, String>()

    private suspend fun expectedHash(release: AppRelease): String {
        release.sha256?.let { return it }
        knownHashes[release.apkUrl]?.let { return it }
        val url = release.checksumsUrl ?: throw UpdateException(UpdateException.Kind.VERIFY)
        val text = try {
            val response = http.get(url) { header(HttpHeaders.UserAgent, "RetroHub") }
            if (!response.status.isSuccess()) throw UpdateException(UpdateException.Kind.NETWORK)
            response.bodyAsText()
        } catch (error: CancellationException) {
            throw error
        } catch (error: UpdateException) {
            throw error
        } catch (_: Exception) {
            throw UpdateException(UpdateException.Kind.NETWORK)
        }
        for (line in text.lines()) {
            val parts = line.trim().split(Regex("\\s+"))
            // `sha256sum ./file` lists the name with a leading `./`.
            if (parts.size == 2 && parts[1].removePrefix("*").removePrefix("./") == release.apkName) {
                return parts[0].lowercase().also { knownHashes[release.apkUrl] = it }
            }
        }
        // Without a published hash the download could not be checked.
        throw UpdateException(UpdateException.Kind.VERIFY)
    }

    /** The APK of [release] already in [folder], when it is complete and its SHA-256 matches; null otherwise. Never downloads it. */
    suspend fun downloaded(release: AppRelease, folder: Path): Path? {
        val target = folder / release.apkName
        return try {
            if (!fs.exists(target) || (release.size > 0 && fs.metadata(target).size != release.size)) return null
            target.takeIf { fs.sha256(target) == expectedHash(release) }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }
    }

    /** Downloads the APK (or reuses a complete earlier download) into [folder] and returns it once its SHA-256 matches. */
    suspend fun download(release: AppRelease, folder: Path, onProgress: (received: Long, total: Long) -> Unit = { _, _ -> }): Path {
        fs.createDirectories(folder)
        // Older downloads are of no use any more.
        fs.list(folder).filter { it.name != release.apkName }.forEach { fs.delete(it, mustExist = false) }
        val expected = expectedHash(release)
        val target = folder / release.apkName
        if (fs.exists(target) && fs.sha256(target) == expected) return target
        val partial = folder / "${release.apkName}.part"
        try {
            http.prepareGet(release.apkUrl) { header(HttpHeaders.UserAgent, "RetroHub") }.execute { response ->
                if (!response.status.isSuccess()) throw UpdateException(UpdateException.Kind.NETWORK)
                val total = response.headers[HttpHeaders.ContentLength]?.toLongOrNull() ?: release.size
                var received = 0L
                fs.sink(partial).buffer().use { sink ->
                    copy(response.bodyAsChannel()) { buffer, count ->
                        sink.write(buffer, 0, count)
                        received += count
                        onProgress(received, total)
                    }
                }
            }
        } catch (error: UpdateException) {
            fs.delete(partial, mustExist = false)
            throw error
        } catch (error: CancellationException) {
            fs.delete(partial, mustExist = false)
            throw error
        } catch (_: Exception) {
            fs.delete(partial, mustExist = false)
            throw UpdateException(UpdateException.Kind.NETWORK)
        }
        if (fs.sha256(partial) != expected) {
            fs.delete(partial)
            throw UpdateException(UpdateException.Kind.VERIFY)
        }
        fs.atomicMove(partial, target)
        return target
    }

    private companion object {
        val APK = Regex("retrohub_[0-9]+\\.apk")
    }
}
