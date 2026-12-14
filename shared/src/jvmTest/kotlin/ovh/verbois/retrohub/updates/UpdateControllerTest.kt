package ovh.verbois.retrohub.updates

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okio.Path
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import ovh.verbois.retrohub.TestApi
import ovh.verbois.retrohub.api.apiHttpClient
import ovh.verbois.retrohub.bytes
import ovh.verbois.retrohub.core.DeviceClass
import ovh.verbois.retrohub.core.Platform
import ovh.verbois.retrohub.core.TokenVault
import ovh.verbois.retrohub.core.UpdateInstall
import ovh.verbois.retrohub.core.sha256
import ovh.verbois.retrohub.data.KeyValueDao
import ovh.verbois.retrohub.data.KeyValueEntity
import ovh.verbois.retrohub.data.KeyValueStore
import ovh.verbois.retrohub.data.SettingsRepository
import ovh.verbois.retrohub.game.LaunchPlan
import ovh.verbois.retrohub.json
import ovh.verbois.retrohub.status
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Offer at launch (once per version, setting respected), silent check and installer launch. */
class UpdateControllerTest {
    private val t = TestApi()
    private val fs = FakeFileSystem()
    private val base = t.server.url("/").toString().trimEnd('/')
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val values = MemoryValues()
    private val apk = ByteArray(5_000) { it.toByte() }

    @AfterTest
    fun close() = t.close()

    private fun platform(github: Boolean = true, version: String = "2026.49.1", install: UpdateInstall? = UpdateInstall.STARTED) =
        UpdatePlatform(fs, github, version, install)

    private fun controller(platform: UpdatePlatform, settings: SettingsRepository = SettingsRepository(KeyValueStore(values), scope)) = UpdateController(
        platform,
        settings,
        GithubUpdater(apiHttpClient(), fs, "owner/retrohub-app", apiBase = base, downloadBase = base),
        scope,
    )

    private fun latest(tag: String = "2026.50.1") = json(
        """{"tag_name":"$tag","draft":false,"prerelease":false,"body":"Notes","assets":[{"name":"retrohub_2026500001.apk","size":${apk.size},
        "browser_download_url":"$base/owner/retrohub-app/releases/download/$tag/retrohub_2026500001.apk","digest":"sha256:${sha256(apk)}"}]}""",
    )

    @Test
    fun aNewerVersionIsOfferedOnlyOncePerVersion() = runTest {
        val settings = SettingsRepository(KeyValueStore(values), scope)
        t.enqueue(latest())
        assertEquals("2026.50.1", controller(platform(), settings).releaseToOffer()?.version)
        // Next launch, same release: no new offer.
        t.enqueue(latest())
        assertNull(controller(platform(), settings).releaseToOffer())
        // A later release is offered again.
        t.enqueue(latest("2026.50.2"))
        assertEquals("2026.50.2", controller(platform(), settings).releaseToOffer()?.version)
    }

    @Test
    fun noOfferWhenUpToDateDisabledOrNotTheGithubBuild() = runTest {
        t.enqueue(latest("2026.49.1"))
        assertNull(controller(platform()).releaseToOffer())

        val off = SettingsRepository(KeyValueStore(values), scope).also { it.updateNow { s -> s.copy(updateCheckAtLaunch = false) } }
        assertNull(controller(platform(), off).releaseToOffer())
        assertNull(controller(platform(github = false)).releaseToOffer())
        assertEquals(1, t.server.requestCount)
    }

    @Test
    fun quietFailureLeavesNoTrace() = runTest {
        t.enqueue(status(500))
        val updates = controller(platform())
        assertNull(updates.releaseToOffer())
        assertEquals(UpdateStage.IDLE, updates.state.value.stage)
    }

    @Test
    fun manualFailureIsShown() = runTest {
        t.enqueue(status(500))
        val updates = controller(platform())
        updates.check()
        assertEquals(UpdateStage.FAILED, updates.state.value.stage)
        assertEquals(UpdateProblem.NETWORK, updates.state.value.problem)
    }

    @Test
    fun installDownloadsThenHandsTheApkToTheSystem() = runTest {
        val host = platform()
        val updates = controller(host)
        t.enqueue(latest())
        updates.check()
        assertEquals(UpdateStage.AVAILABLE, updates.state.value.stage)
        t.enqueue(bytes(apk))
        updates.install()
        withContext(Dispatchers.Default) { withTimeout(5_000) { updates.state.first { it.stage != UpdateStage.DOWNLOADING } } }
        assertEquals(UpdateStage.AVAILABLE, updates.state.value.stage)
        assertEquals(listOf("/cache/updates/retrohub_2026500001.apk".toPath()), host.installed)
    }

    private fun saveApk(content: ByteArray = apk) {
        fs.createDirectories("/cache/updates".toPath())
        fs.write("/cache/updates/retrohub_2026500001.apk".toPath()) { write(content) }
    }

    @Test
    fun anApkAlreadyOnTheDeviceIsInstalledWithoutDownloadingItAgain() = runTest {
        saveApk()
        val host = platform()
        val updates = controller(host)
        t.enqueue(latest())
        updates.check()
        assertTrue(updates.state.value.downloaded)
        updates.install()
        withContext(Dispatchers.Default) { withTimeout(5_000) { updates.state.first { it.stage != UpdateStage.DOWNLOADING } } }
        assertEquals(listOf("/cache/updates/retrohub_2026500001.apk".toPath()), host.installed)
        // Only the release lookup went out: no download.
        assertEquals(1, t.server.requestCount)
    }

    @Test
    fun aDamagedEarlierDownloadIsNotOffered() = runTest {
        saveApk(ByteArray(5_000))
        val updates = controller(platform())
        t.enqueue(latest())
        updates.check()
        assertEquals(false, updates.state.value.downloaded)
    }

    @Test
    fun anInstallerThatThrowsIsAMessageNotACrash() = runTest {
        val updates = controller(platform(install = null))
        t.enqueue(latest())
        updates.check()
        t.enqueue(bytes(apk))
        updates.install()
        withContext(Dispatchers.Default) { withTimeout(5_000) { updates.state.first { it.stage != UpdateStage.DOWNLOADING } } }
        assertEquals(UpdateStage.FAILED, updates.state.value.stage)
        assertEquals(UpdateProblem.INSTALL, updates.state.value.problem)
        // The file is kept: the retry offers to install it.
        assertTrue(updates.state.value.downloaded)
    }

    @Test
    fun missingInstallPermissionIsReported() = runTest {
        val updates = controller(platform(install = UpdateInstall.NEEDS_PERMISSION))
        t.enqueue(latest())
        updates.check()
        t.enqueue(bytes(apk))
        updates.install()
        withContext(Dispatchers.Default) { withTimeout(5_000) { updates.state.first { it.stage != UpdateStage.DOWNLOADING } } }
        assertEquals(UpdateStage.NEEDS_PERMISSION, updates.state.value.stage)
        assertTrue(updates.state.value.release != null)
    }
}

private class MemoryValues : KeyValueDao {
    private val values = MutableStateFlow<Map<String, String>>(emptyMap())
    override suspend fun get(key: String) = values.value[key]
    override fun observe(key: String): Flow<String?> = values.map { it[key] }
    override suspend fun put(entry: KeyValueEntity) {
        values.value += entry.key to entry.value
    }
    override suspend fun remove(key: String) {
        values.value -= key
    }
}

private class UpdatePlatform(
    override val fs: FakeFileSystem,
    override val githubUpdates: Boolean,
    override val appVersion: String,
    private val result: UpdateInstall?,
) : Platform {
    val installed = mutableListOf<Path>()
    override val name = "test"
    override val defaultDeviceName = "Phone"
    override val filesDir = "/app".toPath()
    override val tokenVault = object : TokenVault {
        override fun read(): String? = null
        override fun write(token: String) = Unit
        override fun clear() = Unit
    }
    override val online = MutableStateFlow(true)
    override val gamepadConnected = MutableStateFlow(false)
    override val deviceClass = DeviceClass.CAPABLE
    override val reducedMotion = false
    override fun updateFolder(): Path = "/cache/updates".toPath()
    override fun installUpdate(apk: Path): UpdateInstall {
        installed += apk
        return result ?: error("installer unavailable")
    }
    override fun scheduleSync(delaySeconds: Long) = Unit
    override fun availableCores(): Set<String> = emptySet()
    override fun launchGame(plan: LaunchPlan) = Unit
    override fun freeBytes() = 0L
    override fun meteredNetwork() = false
    override fun openUrl(url: String) = Unit
    override fun vibrate(milliseconds: Long) = Unit
    override fun rumble(strength: Float) = Unit
    override fun schedulePeriodicSync(hours: Int) = Unit
    override fun notify(id: Int, title: String, text: String) = Unit
    override fun startBackgroundDownload(playGameId: String, title: String) = Unit
    override fun sdCardRoot() = null
    override fun playSound(sound: ovh.verbois.retrohub.core.NavSound) = Unit
    override fun batteryLow() = false
    override fun shareLogs(summary: String) = Unit
}
