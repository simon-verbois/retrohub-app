package ovh.verbois.retrohub.ui.console.game

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import ovh.verbois.retrohub.emulation.Consoles
import ovh.verbois.retrohub.game.GameSession
import ovh.verbois.retrohub.resources.*
import ovh.verbois.retrohub.ui.components.LocalReducedMotion
import ovh.verbois.retrohub.ui.console.kit.BandMenu
import ovh.verbois.retrohub.ui.console.kit.BandScrim
import ovh.verbois.retrohub.ui.console.kit.RoundIcon
import ovh.verbois.retrohub.ui.icons.Lucide
import ovh.verbois.retrohub.ui.play.MenuPage
import ovh.verbois.retrohub.ui.play.PauseMenuModel
import ovh.verbois.retrohub.ui.theme.Palette

/** What the icons of the landscape pause band do, left to right. */
private enum class PauseItem(private val labelRes: StringResource, val icon: ImageVector, val page: MenuPage? = null) {
    RESUME(Res.string.console_pause_resume, Lucide.Play),
    SAVE(Res.string.console_pause_save, Lucide.Save, MenuPage.SAVE),
    LOAD(Res.string.console_pause_load, Lucide.FolderOpen, MenuPage.LOAD),
    FAST_FORWARD(Res.string.console_pause_fast_forward, Lucide.FastForward),
    CONTROLS(Res.string.console_pause_controls, Lucide.Gamepad2, MenuPage.CONTROLS),
    SCREENS(Res.string.console_pause_screens, Lucide.Monitor, MenuPage.SCREENS),
    MOVE_CONTROLS(Res.string.console_pause_move_controls, Lucide.Move),
    CHEATS(Res.string.console_pause_cheats, Lucide.Sparkles, MenuPage.CHEATS),
    RESTART(Res.string.console_pause_restart, Lucide.RotateCcw),
    REPORT(Res.string.console_pause_report, Lucide.Share2),
    QUIT(Res.string.console_pause_quit, Lucide.LogOut),
    ;

    /** The label in the current language. */
    val label: String
        @Composable get() = stringResource(labelRes)
}

/**
 * The landscape pause menu, in the standard band menu (see `BandMenu`): a row of round icons at the
 * bottom of the dimmed game, nothing above it at rest. The icons that have a page open it as a panel
 * over themselves; B comes back to the row.
 */
@Composable
fun ConsolePauseBand(model: PauseMenuModel) {
    val reduced = LocalReducedMotion.current
    BandScrim(model.visible, top = 0.4f, bottom = 0.75f) { model.session.resume() }
    AnimatedVisibility(
        model.visible,
        enter = fadeIn(tween(if (reduced) 0 else 160)) + slideInVertically(tween(if (reduced) 0 else 200)) { it / 6 },
        exit = fadeOut(tween(if (reduced) 0 else 120)) + slideOutVertically(tween(if (reduced) 0 else 140)) { it / 6 },
    ) {
        PauseBand(model)
    }
}

@Composable
private fun PauseBand(model: PauseMenuModel) {
    val session = model.session
    val fastForward = model.fastForward
    val page = model.page
    val onPage = model.onPage
    val onEditControls = model.onEditControls
    val onReport = model.onReport

    val items = remember(onEditControls == null, onReport == null) {
        PauseItem.entries.filter { (it != PauseItem.MOVE_CONTROLS || onEditControls != null) && (it != PauseItem.REPORT || onReport != null) }
    }
    val focus = remember { PauseItem.entries.associateWith { FocusRequester() } }
    var last by rememberSaveable { mutableStateOf(0) }
    val shown = items.firstOrNull { it.page == page && page != MenuPage.MAIN }
    BoxWithConstraints(Modifier.fillMaxSize().testTag("pause-menu"), contentAlignment = Alignment.BottomCenter) {
        // The row, its margins and the gap above it.
        val panelHeight = maxHeight - 150.dp
        BandMenu(
            items,
            shown,
            focus,
            top = { current, anchor ->
                // Nothing above the row at rest: the game is already on screen.
                if (current != null) {
                    PausePanel(current, anchor.heightIn(max = panelHeight)) { model.pageBody(current.page ?: MenuPage.MAIN) }
                }
            },
            icon = { item, modifier ->
                val itemLabel = item.label
                RoundIcon(
                    itemLabel,
                    {
                        last = item.ordinal
                        when (item) {
                            PauseItem.RESUME -> session.resume()
                            PauseItem.FAST_FORWARD -> session.toggleFastForward()
                            PauseItem.MOVE_CONTROLS -> onEditControls?.invoke()
                            PauseItem.RESTART -> model.onReset()
                            PauseItem.REPORT -> onReport?.invoke()
                            PauseItem.QUIT -> model.onQuit()
                            else -> item.page?.let(onPage)
                        }
                    },
                    modifier.testTag("pause-${item.name.lowercase()}").semantics { contentDescription = itemLabel },
                    size = 46.dp,
                    labelAbove = true,
                    highlighted = item == shown || (item == PauseItem.FAST_FORWARD && fastForward),
                    onFocus = { if (it) last = item.ordinal },
                ) {
                    if (item == PauseItem.QUIT) {
                        Icon(item.icon, null, Modifier.size(22.dp), tint = Palette.Danger)
                    } else {
                        Icon(item.icon, null, Modifier.size(22.dp))
                    }
                }
            },
            spacing = 12.dp,
            bottom = 20.dp,
        )
    }
    // Back on the row (opening, or closing a page): the focus goes to the icon used last.
    LaunchedEffect(page) {
        if (page != MenuPage.MAIN) return@LaunchedEffect
        withFrameNanos { }
        val target = focus.getValue(PauseItem.entries[last.coerceIn(0, PauseItem.entries.lastIndex)])
        // The band slides in: ask again for a few frames until its icon is placed and takes the focus.
        repeat(8) {
            if (runCatching { target.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            withFrameNanos { }
        }
    }
}

/** The page of an icon, above the row. It takes the focus on its first choice. */
@Composable
private fun PausePanel(item: PauseItem, modifier: Modifier, content: @Composable () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(item) {
        repeat(8) {
            withFrameNanos { }
            if (runCatching { focus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
        }
    }
    Column(
        modifier.widthIn(max = 640.dp).clip(RoundedCornerShape(22.dp)).background(Palette.Deep.copy(alpha = 0.95f)).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(item.label, style = MaterialTheme.typography.titleLarge)
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).focusRequester(focus).focusGroup(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) { content() }
    }
}
