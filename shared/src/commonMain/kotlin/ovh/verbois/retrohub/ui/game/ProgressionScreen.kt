package ovh.verbois.retrohub.ui.game

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.api.ApiException
import ovh.verbois.retrohub.api.SaveContext
import ovh.verbois.retrohub.core.formatDate
import ovh.verbois.retrohub.core.formatPlayTime
import ovh.verbois.retrohub.core.parseInstant
import ovh.verbois.retrohub.resources.*
import ovh.verbois.retrohub.ui.UiController
import ovh.verbois.retrohub.ui.components.Badge
import ovh.verbois.retrohub.ui.components.CenteredMessage
import ovh.verbois.retrohub.ui.components.consoleFocus
import ovh.verbois.retrohub.ui.icons.Lucide
import ovh.verbois.retrohub.ui.theme.Palette

/** Choice of the progression when several versions of a game have saves. */
@Composable
fun ProgressionScreen(controller: UiController, id: String) {
    val container = controller.container
    val games by container.library.games.collectAsState()
    val game = games.firstOrNull { it.id == id } ?: run {
        CenteredMessage(
            stringResource(Res.string.game_progression_missing_title),
            stringResource(Res.string.game_progression_missing_message),
            Lucide.CircleAlert,
        )
        return
    }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }
    val contexts = game.remote.saveContexts
    val newest = contexts.maxByOrNull { parseInstant(it.lastSave?.playedAt ?: it.lastPlayedAt)?.toEpochMilliseconds() ?: 0L }
    fun choose(context: SaveContext) {
        val version = context.versionId ?: return
        busy = context.gameId
        scope.launch {
            try {
                if (context.installed) {
                    container.library.chooseProgression(game, version)
                    controller.show(Res.string.game_progression_chosen, context.label.ifBlank { context.title })
                    controller.nav.back()
                } else {
                    container.api.installOnServer(game.id, version)
                    controller.show(Res.string.game_progression_install_started)
                }
            } catch (error: ApiException) {
                error.message?.let { controller.show(it) } ?: controller.show(Res.string.game_progression_failed)
            } finally {
                busy = null
            }
        }
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                Text(stringResource(Res.string.game_progression_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.displayMedium)
                Text(
                    stringResource(Res.string.game_progression_body, game.title),
                    style = MaterialTheme.typography.bodyLarge,
                    color = Palette.TextDim,
                )
            }
        }
        items(contexts, key = { it.gameId }) { context ->
            val shape = RoundedCornerShape(20.dp)
            Row(
                Modifier.fillMaxWidth().consoleFocus(shape, {
                    choose(context)
                }, focusScale = 1.01f, enabled = busy == null).clip(shape).background(Palette.Glass)
                    .border(
                        if (context ==
                            newest
                        ) {
                            2.dp
                        } else {
                            1.dp
                        },
                        if (context == newest) Palette.Accent else Palette.Line,
                        shape,
                    ).padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Icon(Lucide.History, null, Modifier.size(24.dp), tint = Palette.Select)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(context.label.ifBlank { context.title }, style = MaterialTheme.typography.titleMedium)
                        if (context == newest) Badge(stringResource(Res.string.game_progression_newest), Palette.Accent)
                        if (!context.installed) Badge(stringResource(Res.string.game_progression_to_install), Palette.Warning)
                    }
                    Text(describe(context), style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
                }
                Icon(
                    if (busy ==
                        context.gameId
                    ) {
                        Lucide.RefreshCw
                    } else {
                        Lucide.ChevronRight
                    },
                    null,
                    Modifier.size(20.dp),
                    tint = Palette.TextFaint,
                )
            }
        }
    }
}

/** One line about a version: its last save, play time and number of saves. */
@Composable
fun describe(context: SaveContext): String {
    val parts = mutableListOf<String>()
    context.lastSave?.let { save ->
        val at = parseInstant(save.playedAt)
        if (at != null) {
            parts += stringResource(
                Res.string.game_progression_last_save,
                formatDate(at),
                save.device?.name ?: stringResource(Res.string.game_progression_web),
            )
        }
    }
    if (context.playedSeconds > 0) parts += stringResource(Res.string.game_progression_played, formatPlayTime(context.playedSeconds))
    parts += pluralStringResource(Res.plurals.game_progression_saves, context.saves, context.saves)
    return parts.joinToString(" · ").replaceFirstChar { it.uppercase() }
}
