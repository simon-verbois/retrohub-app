package ovh.verbois.retrohub.updates

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import ovh.verbois.retrohub.TestApi
import ovh.verbois.retrohub.api.apiHttpClient
import ovh.verbois.retrohub.bytes
import ovh.verbois.retrohub.core.sha256
import ovh.verbois.retrohub.json
import ovh.verbois.retrohub.status
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Recherche de la dernière version GitHub, téléchargement vérifié et rejets (URL étrangère, brouillon, empreinte). */
class GithubUpdaterTest {
    private val t = TestApi()
    private val fs = FakeFileSystem()
    private val base = t.server.url("/").toString().trimEnd('/')
    private val updater = GithubUpdater(apiHttpClient(), fs, "owner/retrohub-app", apiBase = base, downloadBase = base)
    private val folder = "/cache/updates".toPath()
    private val apk = ByteArray(30_000) { (it % 241).toByte() }

    @AfterTest
    fun close() = t.close()

    private fun release(
        tag: String = "2026.50.1",
        draft: Boolean = false,
        digest: String? = "sha256:${sha256(apk)}",
        host: String = base,
        extra: String = "",
    ) = """{"tag_name":"$tag","draft":$draft,"prerelease":false,"body":"Notes","assets":[
        {"name":"retrohub_2026500001.apk","size":${apk.size},"browser_download_url":"$host/owner/retrohub-app/releases/download/$tag/retrohub_2026500001.apk"
        ${digest?.let { ""","digest":"$it"""" } ?: ""}},
        {"name":"SHA256SUMS","size":10,"browser_download_url":"$host/owner/retrohub-app/releases/download/$tag/SHA256SUMS"}$extra]}"""

    private fun parse(text: String) = updater.parse(Json.parseToJsonElement(text) as JsonObject)

    @Test
    fun versionCodeFollowsTheGradleFormula() {
        assertEquals(2026500001L, versionCode("2026.50.1"))
        assertEquals(2026490012L, versionCode("2026.49.12"))
        assertNull(versionCode("0.1.0"))
        assertNull(versionCode("v2026.50.1"))
        assertNull(versionCode("2026.54.1"))
    }

    @Test
    fun finalReleaseWithAnApkIsRead() = runTest {
        t.enqueue(json(release()))
        val found = assertNotNull(updater.latest())
        assertEquals("2026.50.1", found.version)
        assertEquals("retrohub_2026500001.apk", found.apkName)
        assertEquals(sha256(apk), found.sha256)
        assertTrue(found.checksumsUrl!!.endsWith("/SHA256SUMS"))
        assertEquals("RetroHub", t.take().headers["User-Agent"])
    }

    @Test
    fun noReleaseYetIsNotAFailure() = runTest {
        t.enqueue(status(404))
        assertNull(updater.latest())
    }

    @Test
    fun serverErrorIsANetworkFailure() = runTest {
        t.enqueue(status(500))
        assertEquals(UpdateException.Kind.NETWORK, assertFailsWith<UpdateException> { updater.latest() }.kind)
    }

    @Test
    fun draftsOtherTagsAndForeignFilesAreIgnored() {
        assertNull(parse(release(draft = true)))
        assertNull(parse(release(tag = "nightly")))
        assertNull(parse(release(host = "https://evil.example")))
        assertNull(parse("""{"tag_name":"2026.50.1","assets":[]}"""))
    }

    @Test
    fun downloadIsVerifiedWithTheDigestThenMovedIntoPlace() = runTest {
        val found = parse(release())!!
        t.enqueue(bytes(apk))
        val progress = mutableListOf<Long>()
        val file = updater.download(found, folder) { received, _ -> progress += received }
        assertEquals(folder / "retrohub_2026500001.apk", file)
        assertEquals(apk.size.toLong(), progress.last())
        assertFalse(fs.exists(folder / "retrohub_2026500001.apk.part"))
        // A complete earlier download is reused without a request.
        assertEquals(file, updater.download(found, folder))
        assertEquals(1, t.server.requestCount)
    }

    @Test
    fun hashComesFromSha256SumsWhenGithubGivesNone() = runTest {
        val found = parse(release(digest = null))!!
        t.enqueue(bytes("${sha256(apk)}  ./retrohub_2026500001.apk\n".encodeToByteArray()))
        t.enqueue(bytes(apk))
        updater.download(found, folder)
        assertTrue(fs.exists(folder / "retrohub_2026500001.apk"))
    }

    @Test
    fun mismatchDeletesTheFile() = runTest {
        val found = parse(release())!!
        t.enqueue(bytes(apk.reversedArray()))
        assertEquals(UpdateException.Kind.VERIFY, assertFailsWith<UpdateException> { updater.download(found, folder) }.kind)
        assertTrue(fs.list(folder).isEmpty())
    }

    @Test
    fun withoutAnyPublishedHashNothingIsDownloaded() = runTest {
        val found = parse(release(digest = null))!!.copy(checksumsUrl = null)
        assertEquals(UpdateException.Kind.VERIFY, assertFailsWith<UpdateException> { updater.download(found, folder) }.kind)
        assertEquals(0, t.server.requestCount)
    }

    @Test
    fun olderDownloadsAreRemoved() = runTest {
        fs.createDirectories(folder)
        fs.write(folder / "retrohub_2026490001.apk") { writeUtf8("old") }
        val found = parse(release())!!
        t.enqueue(bytes(apk))
        updater.download(found, folder)
        assertEquals(listOf("retrohub_2026500001.apk"), fs.list(folder).map { it.name })
    }
}
