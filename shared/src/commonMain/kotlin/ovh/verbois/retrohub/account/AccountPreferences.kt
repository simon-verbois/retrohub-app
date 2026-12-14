package ovh.verbois.retrohub.account

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import ovh.verbois.retrohub.api.ApiException
import ovh.verbois.retrohub.api.RetroHubApi
import ovh.verbois.retrohub.data.SettingsRepository
import ovh.verbois.retrohub.emulation.Consoles

/**
 * Account preferences shared with the web: the emulator per console (when it also exists on the
 * web). PUT /settings replaces the whole object: read it again, change one key, send the rest back
 * untouched (gamepad bindings, volume and the web's theme included).
 */
class AccountPreferences(
    private val api: RetroHubApi,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
    /** Browser cores per console (GET /native/consoles), the only ones the web accepts. */
    private val webCores: suspend () -> Map<String, List<String>>,
) {
    /** Reads the account (at every sync): the account is authoritative for these settings. */
    suspend fun pull() {
        val remote = api.preferences()
        settings.updateNow { current -> merge(current, remote) }
    }

    /** Chosen emulator: shared only if the web can run it too. */
    fun setCore(console: String, core: String) {
        settings.update { it.withConsole(console) { c -> c.copy(core = core) } }
        scope.launch {
            val web = runCatching { webCores()[console].orEmpty() }.getOrDefault(emptyList())
            if (core !in web) return@launch
            pushNow { prefs ->
                val cores = (prefs["cores"] as? JsonObject).orEmpty() + (console to JsonPrimitive(core))
                JsonObject(prefs + ("cores" to JsonObject(cores)))
            }
        }
    }

    private suspend fun pushNow(change: (JsonObject) -> JsonObject) {
        try {
            api.putPreferences(JsonObject(change(api.preferences())))
        } catch (_: ApiException) {
            // Offline or refused: the local setting stays, the account is read again at the next sync.
        }
    }

    companion object {
        fun merge(current: ovh.verbois.retrohub.emulation.AppSettings, remote: JsonObject): ovh.verbois.retrohub.emulation.AppSettings {
            var next = current
            (remote["cores"] as? JsonObject)?.forEach { (console, value) ->
                val core = (value as? JsonPrimitive)?.content ?: return@forEach
                if (Consoles[console]?.cores?.contains(core) == true) next = next.withConsole(console) { it.copy(core = core) }
            }
            return next
        }
    }
}
