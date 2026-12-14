package ovh.verbois.retrohub.api

import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.content.OutgoingContent
import io.ktor.http.contentType
import io.ktor.http.encodeURLParameter
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.readAvailable
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okio.FileSystem
import okio.Path
import okio.buffer
import okio.use
import org.jetbrains.compose.resources.getString
import ovh.verbois.retrohub.core.sha256
import ovh.verbois.retrohub.resources.*

val ApiJson =
    Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
        coerceInputValues = true
    }

/** What the API knows about the current session: the server address and the device token. */
interface ApiSession {
    val server: String?
    val token: String?

    /** A 401 on an authenticated route: forget the token and go back to sign-in. */
    suspend fun onUnauthorized(message: String)
}

sealed interface LibraryResult {
    data object NotModified : LibraryResult

    data class Updated(val manifest: LibraryManifest, val etag: String?) : LibraryResult
}

data class DownloadedSave(val revision: Int, val core: String, val romSha256: String, val sha256: String)

/**
 * Client of RetroHub's native API. Routes live under /api/v1; errors become [ApiException]s. A 503
 * maintenance response is retried in place when the wait is short, otherwise it surfaces as
 * [ApiException.Maintenance] so the background task reschedules itself. Every request carries
 * `Accept-Language` with the interface language, so the server's messages match the app.
 */
class RetroHubApi(
    private val http: HttpClient,
    private val session: ApiSession,
    private val wait: suspend (Long) -> Unit = { delay(it * 1000) },
    private val maxInlineWaitSeconds: Long = 30,
    private val maxMaintenanceRetries: Int = 3,
    private val language: () -> String = ::uiLanguageCode,
) {
    /** Only the two consented report contracts may be used by the persisted outbox. */
    suspend fun sendReport(route: String, body: String, id: String) {
        require(route in setOf("/native/diagnostics", "/native/bug-reports"))
        // A maintenance retry must never pick up another account's token after a sign-in change.
        val destination = api(route)
        val token = session.token ?: throw ApiException.Unauthorized(getString(Res.string.api_unauthorized_link))
        val response = try {
            request(
                HttpMethod.Post,
                destination,
                authenticated = false,
                json = body,
                headers = listOf(HttpHeaders.Authorization to "Bearer $token"),
            ) { it.bodyAsText() }
        } catch (error: ApiException.Unauthorized) {
            if (session.token == token) session.onUnauthorized(error.message.orEmpty())
            throw error
        }
        val accepted = runCatching { ApiJson.parseToJsonElement(response).jsonObject["id"]?.jsonPrimitive?.content }.getOrNull()
        if (accepted != id) throw ApiException.UnsupportedServer(getString(Res.string.api_report_unconfirmed))
    }

    // ---- Discovery and sign-in --------------------------------------------------------------

    suspend fun status(server: String): ServerStatus {
        val text =
            request(HttpMethod.Get, "$server/api/v1/native/status", authenticated = false) { it.bodyAsText() }
        val status =
            try {
                ApiJson.decodeFromString(ServerStatus.serializer(), text)
            } catch (_: SerializationException) {
                throw ApiException.UnsupportedServer(getString(Res.string.api_no_server_here))
            } catch (_: IllegalArgumentException) {
                throw ApiException.UnsupportedServer(getString(Res.string.api_no_server_here))
            }
        if (status.apiVersion != SUPPORTED_API_VERSION) {
            throw ApiException.UnsupportedServer(getString(Res.string.api_incompatible_server, status.serverVersion))
        }
        return status
    }

    suspend fun login(server: String, body: TokenRequest): TokenResponse = decode(
        request(HttpMethod.Post, "$server/api/v1/auth/token", authenticated = false, json = encode(TokenRequest.serializer(), body)) {
            it.bodyAsText()
        },
        TokenResponse.serializer(),
    )

    suspend fun pair(server: String, body: PairRequest): TokenResponse = decode(
        request(HttpMethod.Post, "$server/api/v1/auth/pair", authenticated = false, json = encode(PairRequest.serializer(), body)) {
            it.bodyAsText()
        },
        TokenResponse.serializer(),
    )

    suspend fun revokeOwnToken() {
        request(HttpMethod.Delete, api("/auth/token")) { }
    }

    /** Consume the native event stream inside the response scope so cancellation closes it. */
    suspend fun libraryEvents(lastEventId: String?, receive: suspend (LibraryEvent) -> Unit) {
        val headers = listOfNotNull(
            HttpHeaders.Accept to "text/event-stream",
            lastEventId?.takeIf { it.length <= 256 }?.let { "Last-Event-ID" to it },
        )
        request(HttpMethod.Get, api("/native/events"), headers = headers, streaming = true) { response ->
            val type = response.headers[HttpHeaders.ContentType]?.substringBefore(';')?.trim()
            if (response.status.value != 200 || !type.equals("text/event-stream", ignoreCase = true)) {
                throw ApiException.UnsupportedServer(getString(Res.string.api_no_live_updates))
            }
            val expired = getString(Res.string.api_unauthorized_expired)
            readLibraryEvents(response.bodyAsChannel(), lastEventId, receive) { session.onUnauthorized(expired) }
        }
    }

    /** Proposed routes: callers require the account_avatars capability (server request 8). */
    suspend fun avatarCatalog(): AvatarCatalog = get("/account/avatars", AvatarCatalog.serializer())

    suspend fun accountAvatar(): AvatarSelection = get("/account/avatar", AvatarSelection.serializer())

    suspend fun updateAvatar(avatarId: String?): AvatarSelection {
        // Keep an explicit null for reset even though other API models omit nullable fields.
        val value = avatarId?.let { JsonPrimitive(it) } ?: kotlinx.serialization.json.JsonNull
        val body = JsonObject(mapOf("avatar_id" to value))
        return decode(request(HttpMethod.Put, api("/account/avatar"), json = body.toString()) { it.bodyAsText() }, AvatarSelection.serializer())
    }

    suspend fun devices(): List<DeviceItem> = get("/account/devices", kotlinx.serialization.builtins.ListSerializer(DeviceItem.serializer()))

    // ---- Account ----

    /** Account preferences, shared with the web (GET/PUT /settings, the whole object). */
    suspend fun preferences(): kotlinx.serialization.json.JsonObject =
        ApiJson.parseToJsonElement(request(HttpMethod.Get, api("/settings")) { it.bodyAsText() }) as kotlinx.serialization.json.JsonObject

    suspend fun putPreferences(preferences: kotlinx.serialization.json.JsonObject) {
        request(HttpMethod.Put, api("/settings"), json = preferences.toString()) { }
    }

    suspend fun changePassword(change: PasswordChange) {
        request(HttpMethod.Post, api("/account/password"), json = encode(PasswordChange.serializer(), change)) { }
    }

    suspend fun security(): AccountSecurity = get("/account/security", AccountSecurity.serializer())

    suspend fun revokeSession(id: String) {
        request(HttpMethod.Delete, api("/account/sessions/$id")) { }
    }

    suspend fun revokeDevice(id: String) {
        request(HttpMethod.Delete, api("/account/devices/$id")) { }
    }

    suspend fun createPairingCode(): PairingCode =
        decode(request(HttpMethod.Post, api("/account/devices/pairing"), json = "{}") { it.bodyAsText() }, PairingCode.serializer())

    /** Renames a device (route requested from the server, see docs/server-requests.md). */
    suspend fun renameDevice(id: String, name: String) {
        request(HttpMethod.Patch, api("/account/devices/$id"), json = encode(DeviceRename.serializer(), DeviceRename(name))) { }
    }

    // ---- Library ------------------------------------------------------------------------------

    suspend fun library(etag: String?): LibraryResult =
        request(HttpMethod.Get, api("/native/library"), headers = listOfNotNull(etag?.let { HttpHeaders.IfNoneMatch to it })) {
            if (it.status.value == 304) {
                LibraryResult.NotModified
            } else {
                LibraryResult.Updated(decode(it.bodyAsText(), LibraryManifest.serializer()), it.headers[HttpHeaders.ETag])
            }
        }

    suspend fun consoles(): List<ConsoleCapabilities> = get("/native/consoles", kotlinx.serialization.builtins.ListSerializer(ConsoleCapabilities.serializer()))

    suspend fun gameMods(gameId: String, installers: Set<String> = emptySet()): ModCatalogue = request(
        HttpMethod.Get,
        api("/native/games/${modGameId(gameId)}/mods"),
        headers = listOf("X-Mod-Installers" to installers.sorted().joinToString(",")),
    ) { decode(it.bodyAsText(), ModCatalogue.serializer()) }

    suspend fun updateModProfile(gameId: String, update: ModProfileUpdate): ModProfile = request(
        HttpMethod.Put,
        api("/native/games/${modGameId(gameId)}/mods/profile"),
        json = encode(ModProfileUpdate.serializer(), update),
    ) { decode(it.bodyAsText(), ModProfile.serializer()) }

    private fun modGameId(id: String): String = id.also {
        require(Regex("[A-Za-z0-9_.:-]{1,200}").matches(it) && it != "." && it != "..")
    }

    suspend fun catalogue(query: CatalogueQuery): CataloguePage {
        val parameters = listOfNotNull(
            "q" to query.search.take(250), "page" to query.page.coerceAtLeast(1).toString(), "limit" to "24",
            "sort" to query.sort,
            // `prefer_french`: servers published before `prefer_language`, which would otherwise put French first.
            "prefer_french" to (query.preferLanguage == "fr").toString(),
            query.preferLanguage.takeIf { Regex("[a-z]{2}").matches(it) }?.let { "prefer_language" to it },
            query.console.takeIf { it.isNotBlank() }?.let { "console" to it },
            query.language.takeIf { it.isNotBlank() }?.let { "language" to it },
            query.installed?.let { "installed" to it.toString() },
            query.source.takeIf { it.isNotBlank() }?.let { "source" to it },
            query.genre.takeIf { it.isNotBlank() }?.let { "genre" to it },
            query.year?.let { "year" to it.toString() },
        ).joinToString("&") { (key, value) -> "$key=${value.encodeURLParameter()}" }
        return get("/games?$parameters", CataloguePage.serializer())
    }

    suspend fun catalogueGame(id: String): CatalogueGame = get("/games/$id", CatalogueGame.serializer())
    suspend fun catalogueSources(): List<CatalogueSource> = get("/sources", kotlinx.serialization.builtins.ListSerializer(CatalogueSource.serializer()))
    suspend fun sourceFiles(gameId: String, versionId: String): List<SourceFile> =
        get("/games/$gameId/versions/$versionId/files", kotlinx.serialization.builtins.ListSerializer(SourceFile.serializer()))
    suspend fun serverJob(id: String): ServerJob = get("/jobs/$id", ServerJob.serializer())
    suspend fun activeServerDownloads(): List<ServerJob> =
        get("/jobs?kind=download&status=active", kotlinx.serialization.builtins.ListSerializer(ServerJob.serializer()))
    suspend fun serverJobFiles(id: String): List<SourceFile> = get("/jobs/$id/files", kotlinx.serialization.builtins.ListSerializer(SourceFile.serializer()))

    suspend fun downloadToServer(gameId: String, versionId: String, fileId: String? = null): ServerJob = request(
        HttpMethod.Post,
        api("/games/$gameId/download"),
        json = encode(ServerDownloadRequest.serializer(), ServerDownloadRequest(versionId, fileId)),
    ) { decode(it.bodyAsText(), ServerJob.serializer()) }

    suspend fun retryServerDownload(id: String, fileId: String? = null): ServerJob = request(
        HttpMethod.Post,
        api("/jobs/$id/retry"),
        json = encode(ServerRetryRequest.serializer(), ServerRetryRequest(fileId)),
    ) { decode(it.bodyAsText(), ServerJob.serializer()) }

    suspend fun cancelServerDownload(id: String) {
        request(HttpMethod.Post, api("/jobs/$id/cancel")) {}
    }

    suspend fun updateLibrary(id: String, update: LibraryUpdate) {
        request(HttpMethod.Put, api("/library/$id"), json = encode(LibraryUpdate.serializer(), update)) { }
    }

    /** Asks the server to install a version of a source (background job on the server). */
    suspend fun installOnServer(gameId: String, versionId: String) {
        request(
            HttpMethod.Post,
            api("/games/$gameId/download"),
            json = encode(LibraryUpdate.serializer(), LibraryUpdate(versionId = versionId)),
        ) {
        }
    }

    // ---- Files (ROMs, BIOS, artwork) ----------------------------------------------------------

    /**
     * Downloads [url] (a server address, relative or absolute) and hands the response to [consume].
     * [rangeStart] > 0 asks for the rest of a partial file.
     */
    suspend fun <T> download(url: String, rangeStart: Long = 0, consume: suspend (status: Int, contentRange: String?, body: ByteReadChannel) -> T): T = request(
        HttpMethod.Get,
        resolve(url),
        headers = if (rangeStart > 0) listOf(HttpHeaders.Range to "bytes=$rangeStart-") else emptyList(),
        okStatuses = setOf(206),
    ) { consume(it.status.value, it.headers[HttpHeaders.ContentRange], it.bodyAsChannel()) }

    // ---- Saves --------------------------------------------------------------------------------

    suspend fun saveVersions(gameId: String, kind: String, slot: Int): List<RemoteSave> =
        get("/games/$gameId/saves/$kind/$slot/versions", kotlinx.serialization.builtins.ListSerializer(RemoteSave.serializer()))

    /**
     * Downloads a revision into [target] and checks X-Content-SHA256; a damaged body is downloaded
     * once more before giving up.
     */
    suspend fun readSave(gameId: String, kind: String, slot: Int, revision: Int?, fs: FileSystem, target: Path): DownloadedSave {
        repeat(2) { attempt ->
            val query = revision?.let { "?revision=$it" } ?: ""
            val result =
                request(HttpMethod.Get, api("/games/$gameId/saves/$kind/$slot$query")) { response ->
                    val partial = target.parent!!.resolve(target.name + ".part")
                    fs.sink(partial).buffer().use { sink -> copy(response.bodyAsChannel()) { b, n -> sink.write(b, 0, n) } }
                    val actual = fs.sha256(partial)
                    val expected = response.headers["X-Content-SHA256"]
                    if (expected != null && !expected.equals(actual, ignoreCase = true)) {
                        fs.delete(partial)
                        null
                    } else {
                        fs.atomicMove(partial, target)
                        DownloadedSave(
                            revision =
                            response.headers[HttpHeaders.ETag]?.trim('"', ' ')?.removePrefix("W/")?.trim('"')?.toIntOrNull() ?: revision
                                ?: 0,
                            core = response.headers["X-Save-Core"] ?: "",
                            romSha256 = response.headers["X-ROM-SHA256"] ?: "",
                            sha256 = actual,
                        )
                    }
                }
            if (result != null) return result
            if (attempt == 1) throw ApiException.Offline(message = getString(Res.string.api_offline))
        }
        throw ApiException.Offline(message = getString(Res.string.api_offline))
    }

    data class SaveUpload(
        val gameId: String,
        val kind: String,
        val slot: Int,
        val baseRevision: Int,
        val saveEpoch: String,
        val romSha256: String,
        val core: String,
        val playedAt: String?,
        val coreBuild: String? = null,
        val modFingerprint: String? = null,
    )

    /** Uploads the [source] file; returns the new revision, or throws SaveConflict on a 409. */
    suspend fun putSave(upload: SaveUpload, fs: FileSystem, source: Path): RemoteSave {
        val size = fs.metadata(source).size ?: 0L
        val digest = fs.sha256(source)
        repeat(2) { attempt ->
            try {
                val text =
                    request(
                        HttpMethod.Put,
                        api("/games/${upload.gameId}/saves/${upload.kind}/${upload.slot}"),
                        headers =
                        listOfNotNull(
                            HttpHeaders.IfMatch to upload.baseRevision.toString(),
                            "X-Save-Epoch" to upload.saveEpoch,
                            "X-ROM-SHA256" to upload.romSha256,
                            "X-Emulator-Core" to upload.core,
                            upload.coreBuild?.let { "X-Emulator-Build" to it },
                            upload.modFingerprint?.let { "X-Mod-Fingerprint" to it },
                            upload.playedAt?.let { "X-Played-At" to it },
                            "X-Content-SHA256" to digest,
                        ),
                        body = FileContent(fs, source, size),
                    ) { it.bodyAsText() }
                return decode(text, RemoteSave.serializer())
            } catch (error: ApiException.Http) {
                // 400: the received body does not match X-Content-SHA256 (upload cut short), so send it again.
                if (error.status != 400 || attempt == 1) throw error
            }
        }
        error("unreachable")
    }

    // ---- Offline sessions --------------------------------------------------------------------

    suspend fun postSessions(sessions: List<OfflineSession>): SessionResults {
        require(sessions.size <= MAX_SESSIONS_PER_BATCH)
        val text =
            request(HttpMethod.Post, api("/native/sessions"), json = encode(SessionBatch.serializer(), SessionBatch(sessions))) {
                it.bodyAsText()
            }
        return decode(text, SessionResults.serializer())
    }

    // ---- Plumbing -----------------------------------------------------------------------------

    /** Absolute address of a server path; the screens only call it once a server is chosen. */
    fun resolve(url: String): String = ServerAddress.resolve(session.server ?: throw ApiException.Unauthorized("Choose your RetroHub server first."), url)

    private suspend fun requireServer(): String = session.server ?: throw ApiException.Unauthorized(getString(Res.string.api_choose_server))

    private suspend fun api(path: String): String = requireServer().trimEnd('/') + "/api/v1" + path

    private suspend fun <T> get(path: String, serializer: kotlinx.serialization.KSerializer<T>): T =
        decode(request(HttpMethod.Get, api(path)) { it.bodyAsText() }, serializer)

    private fun <T> encode(serializer: kotlinx.serialization.KSerializer<T>, value: T): String = ApiJson.encodeToString(serializer, value)

    private suspend fun <T> decode(text: String, serializer: kotlinx.serialization.KSerializer<T>): T = try {
        ApiJson.decodeFromString(serializer, text)
    } catch (error: SerializationException) {
        throw ApiException.Http(0, getString(Res.string.api_unexpected_response))
    } catch (error: IllegalArgumentException) {
        throw ApiException.Http(0, getString(Res.string.api_unexpected_response))
    }

    private suspend fun <T> request(
        method: HttpMethod,
        url: String,
        authenticated: Boolean = true,
        headers: List<Pair<String, String>> = emptyList(),
        json: String? = null,
        body: OutgoingContent? = null,
        okStatuses: Set<Int> = emptySet(),
        streaming: Boolean = false,
        handle: suspend (HttpResponse) -> T,
    ): T {
        var retries = 0
        while (true) {
            try {
                val token = if (authenticated) session.token ?: throw ApiException.Unauthorized(getString(Res.string.api_unauthorized_link)) else null
                return http.prepareRequest {
                    this.method = method
                    url(url)
                    header(HttpHeaders.AcceptLanguage, language())
                    if (token != null) header(HttpHeaders.Authorization, "Bearer $token")
                    headers.forEach { (name, value) -> header(name, value) }
                    applyBody(json, body)
                }.execute { response ->
                    val code = response.status.value
                    if (code in 200..299 || code == 304 || code in okStatuses) {
                        handle(response)
                    } else {
                        throw failure(response, authenticated)
                    }
                }
            } catch (error: ApiException.Maintenance) {
                if (streaming || retries >= maxMaintenanceRetries || error.retryAfterSeconds > maxInlineWaitSeconds) throw error
                retries++
                wait(error.retryAfterSeconds)
            } catch (error: ApiException) {
                throw error
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                throw ApiException.Offline(error, getString(Res.string.api_offline))
            }
        }
    }

    private fun HttpRequestBuilder.applyBody(json: String?, body: OutgoingContent?) {
        when {
            json != null -> {
                contentType(ContentType.Application.Json)
                setBody(json)
            }

            body != null -> setBody(body)
        }
    }

    private suspend fun failure(response: HttpResponse, authenticated: Boolean): ApiException {
        val code = response.status.value
        val text = runCatching { response.bodyAsText() }.getOrDefault("")
        val detail = runCatching { ApiJson.parseToJsonElement(text).jsonObject["detail"] }.getOrNull()
        val message =
            when (detail) {
                is JsonPrimitive -> detail.content
                is JsonObject -> detail["message"]?.jsonPrimitive?.content
                is JsonArray -> getString(Res.string.api_request_refused)
                else -> null
            } ?: defaultMessage(code)
        return when {
            code == 401 -> {
                if (authenticated) session.onUnauthorized(message)
                ApiException.Unauthorized(message)
            }

            code == 503 ->
                ApiException.Maintenance(response.headers[HttpHeaders.RetryAfter]?.trim()?.toLongOrNull() ?: 30, getString(Res.string.api_maintenance))

            code == 409 && detail is JsonObject && detail["current_revision"] != null ->
                ApiException.SaveConflict(detail["current_revision"]!!.jsonPrimitive.intOrNull ?: 0, message)

            else -> ApiException.Http(code, message, response.headers[HttpHeaders.RetryAfter]?.trim()?.toLongOrNull())
        }
    }

    private suspend fun defaultMessage(code: Int): String = when (code) {
        401 -> getString(Res.string.api_unauthorized_expired)
        404 -> getString(Res.string.api_not_found)
        413 -> getString(Res.string.api_save_too_large)
        429 -> getString(Res.string.api_too_many_attempts)
        in 500..599 -> getString(Res.string.api_server_problem)
        else -> getString(Res.string.api_refused_status, code)
    }

    companion object {
        const val MAX_SESSIONS_PER_BATCH = 200
    }
}

/** Upload body read from a file, without loading it all in memory (GameCube states reach 128 MB). */
private class FileContent(private val fs: FileSystem, private val path: Path, private val size: Long) : OutgoingContent.WriteChannelContent() {
    override val contentLength: Long get() = size
    override val contentType: ContentType get() = ContentType.Application.OctetStream

    override suspend fun writeTo(channel: ByteWriteChannel) {
        fs.source(path).buffer().use { source ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = source.read(buffer, 0, buffer.size)
                if (read == -1) break
                channel.writeFully(buffer, 0, read)
            }
        }
    }
}

/** Copies a Ktor channel in 64 KiB blocks. */
suspend fun copy(channel: ByteReadChannel, write: (ByteArray, Int) -> Unit): Long {
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    while (true) {
        val read = channel.readAvailable(buffer, 0, buffer.size)
        if (read == -1) break
        if (read > 0) {
            write(buffer, read)
            total += read
        }
    }
    return total
}
