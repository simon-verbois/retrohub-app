package ovh.verbois.retrohub.ui.game

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.api.ApiException
import ovh.verbois.retrohub.core.formatPlayedAt
import ovh.verbois.retrohub.core.parseInstant
import ovh.verbois.retrohub.resources.*
import ovh.verbois.retrohub.sync.PushResult
import ovh.verbois.retrohub.ui.UiController
import ovh.verbois.retrohub.ui.components.Badge
import ovh.verbois.retrohub.ui.components.CenteredMessage
import ovh.verbois.retrohub.ui.components.GlassButton
import ovh.verbois.retrohub.ui.components.PixelCard
import ovh.verbois.retrohub.ui.components.PrimaryButton
import ovh.verbois.retrohub.ui.icons.Lucide
import ovh.verbois.retrohub.ui.theme.Palette
import kotlin.time.Instant

/**
 * Save conflict: the two versions side by side, with date and device; the newest is highlighted but
 * the player always chooses explicitly. Nothing is overwritten without them.
 */
@Composable
fun ConflictScreen(controller: UiController, gameId: String?) {
    val container = controller.container
    val saves by remember(gameId) {
        if (gameId == null) container.saveStore.observeAll() else container.saveStore.observe(gameId)
    }.collectAsState(initial = null)
    val games by container.library.games.collectAsState()
    val conflicts = saves?.filter { it.inConflict }?.sortedWith(compareBy({ it.gameId }, { it.kind }, { it.slot }))
    val save = conflicts?.firstOrNull()
    val currentGameId = save?.gameId ?: gameId
    val game = games.firstOrNull {
        it.playGameId == currentGameId || it.id == currentGameId || it.remote.modSaveContexts.any { c -> c.gameId == currentGameId }
    }
    var busy by remember(gameId) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    if (conflicts == null) {
        CenteredMessage(stringResource(Res.string.game_conflict_loading), "", Lucide.Cloud)
        return
    }
    if (conflicts.isEmpty()) {
        CenteredMessage(
            stringResource(Res.string.game_conflict_ok_title),
            stringResource(Res.string.game_conflict_ok_message),
            Lucide.CircleCheck,
        ) {
            if (game != null) {
                PrimaryButton(stringResource(Res.string.game_play), {
                    controller.nav.back()
                    controller.play(game)
                }, icon = Lucide.Play)
            }
        }
        return
    }
    if (save == null) return
    val first = remember { FocusRequester() }
    fun resolve(keepLocal: Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                if (keepLocal) {
                    val result = container.saveSync.keepLocal(save, container.library.saveEpoch())
                    if (result is PushResult.Conflict) {
                        controller.show(Res.string.game_conflict_race)
                    }
                } else {
                    container.saveSync.keepServer(save)
                }
                container.sync.refreshCounts()
            } catch (error: ApiException.Offline) {
                controller.show(Res.string.game_conflict_offline)
            } catch (error: ApiException) {
                error.message?.let { controller.show(it) } ?: controller.show(Res.string.game_conflict_failed)
            } finally {
                busy = false
            }
        }
    }
    val localAt = parseInstant(save.localPlayedAt)
    val serverAt = parseInstant(save.conflictPlayedAt)
    val localNewer = localAt != null && (serverAt == null || localAt > serverAt)
    val gameTitle = game?.title ?: stringResource(Res.string.game_conflict_this_game)
    val slot = slotLabel(save.kind, save.slot)
    val keepLabel = stringResource(Res.string.game_conflict_keep)
    val phoneDevice = stringResource(Res.string.game_conflict_device_phone)
    val webDevice = stringResource(Res.string.game_conflict_device_web)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val sideBySide = maxWidth >= 460.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(Res.string.game_conflict_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            Text(
                stringResource(Res.string.game_conflict_subtitle, gameTitle, slot) + "\n" + stringResource(Res.string.game_conflict_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = Palette.TextDim,
            )
            val cards: @Composable (Modifier) -> Unit = { modifier ->
                VersionCard(
                    stringResource(Res.string.game_conflict_on_phone),
                    Lucide.Smartphone,
                    localAt,
                    phoneDevice,
                    localNewer,
                    keepLabel,
                    busy,
                    { resolve(true) },
                    modifier.then(if (localNewer) Modifier.focusRequester(first) else Modifier),
                )
                VersionCard(
                    stringResource(Res.string.game_conflict_on_server),
                    Lucide.Cloud,
                    serverAt,
                    save.conflictDevice ?: webDevice,
                    !localNewer,
                    keepLabel,
                    busy,
                    { resolve(false) },
                    modifier.then(if (!localNewer) Modifier.focusRequester(first) else Modifier),
                )
            }
            if (sideBySide) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { cards(Modifier.weight(1f)) }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { cards(Modifier.fillMaxWidth()) }
            }
            if (conflicts.size >
                1
            ) {
                Text(
                    pluralStringResource(Res.plurals.game_conflict_others, conflicts.size - 1, conflicts.size - 1),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Palette.TextDim,
                )
            }
        }
    }
    LaunchedEffect(save.gameId, save.kind, save.slot) { runCatching { first.requestFocus() } }
}

@Composable
private fun VersionCard(
    title: String,
    icon: ImageVector,
    playedAt: Instant?,
    device: String,
    newest: Boolean,
    action: String,
    busy: Boolean,
    onChoose: () -> Unit,
    modifier: Modifier,
) {
    val shape = PixelCard
    Column(
        modifier.clip(
            shape,
        ).background(Palette.Glass).border(if (newest) 2.dp else 1.dp, if (newest) Palette.Accent else Palette.Line, shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(icon, null, Modifier.size(20.dp), tint = Palette.Select)
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        }
        if (newest) Badge(stringResource(Res.string.game_conflict_newest), Palette.Accent)
        Text(
            playedAt?.let { formatPlayedAt(it) } ?: stringResource(Res.string.game_conflict_date_unknown),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(device, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
        if (newest) {
            PrimaryButton(action, onChoose, Modifier.widthIn(min = 180.dp).padding(top = 6.dp), icon = Lucide.Check, loading = busy)
        } else {
            GlassButton(action, onChoose, Modifier.widthIn(min = 180.dp).padding(top = 6.dp), icon = Lucide.Check, enabled = !busy)
        }
    }
}

/** The name of a save slot in the current language. */
@Composable
fun slotLabel(kind: String, slot: Int): String = when {
    kind == "sram" -> stringResource(Res.string.game_slot_sram)
    slot == 0 -> stringResource(Res.string.game_slot_auto)
    else -> stringResource(Res.string.game_slot_number, slot)
}
