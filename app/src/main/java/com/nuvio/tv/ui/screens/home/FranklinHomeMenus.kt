package com.nuvio.tv.ui.screens.home

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.ui.res.stringResource
import com.jio.franklin.ui.components.FranklinActionMenu
import com.jio.franklin.ui.components.FranklinMenuAction
import com.jio.franklin.ui.icons.FranklinIcons
import com.nuvio.tv.R
import com.nuvio.tv.core.launcher.WatchNextProgramItem
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.ui.screens.stream.rememberRememberedSourceLabel

/** A ready menu: what the poster's hold-OK menu shows (built where the poster's state lives). */
@Immutable
data class FranklinHomeMenuModel(
    val title: String,
    val subtitle: String? = null,
    val sections: List<List<FranklinMenuAction>>,
)

/**
 * What the home tiles' hold-OK menus can do (Paper 11 · "Home · Continue Watching (hold OK
 * menu)"). Built by [HomeScreen], which owns the view model and navigation.
 */
@Stable
class FranklinHomeMenuActions(
    val resume: (ContinueWatchingItem) -> Unit,
    val changeSource: (ContinueWatchingItem) -> Unit,
    val startFromBeginning: (ContinueWatchingItem) -> Unit,
    val details: (ContinueWatchingItem) -> Unit,
    val markWatched: (ContinueWatchingItem) -> Unit,
    val remove: (ContinueWatchingItem) -> Unit,
    /** Download for this item, or null when it can't be downloaded. */
    val download: (ContinueWatchingItem) -> (() -> Unit)?,
    /** Hold OK on a catalog poster: loads its state and opens [posterMenu]. */
    val posterLongPress: (MetaPreview, String) -> Unit,
    /** The menu of the poster held last, while it is open. */
    val posterMenu: FranklinHomeMenuModel?,
    val dismissPosterMenu: () -> Unit,
)

private fun ContinueWatchingItem.videoIdForSource(): String = when (this) {
    is ContinueWatchingItem.InProgress -> progress.videoId.ifBlank { progress.contentId }
    is ContinueWatchingItem.NextUp -> info.videoId
}

/** A Continue Watching card's hold-OK menu: play (with its source), change source, and the rest. */
@Composable
internal fun ContinueWatchingMenu(
    item: ContinueWatchingItem,
    actions: FranklinHomeMenuActions,
    onDismiss: () -> Unit,
) {
    val isEpisode = item.season() != null || item is ContinueWatchingItem.NextUp
    val source = rememberRememberedSourceLabel(
        contentType = item.contentType(),
        videoId = item.videoIdForSource(),
        contentId = item.contentId(),
        isEpisode = isEpisode
    )
    val (title, subtitle) = when (item) {
        is ContinueWatchingItem.InProgress -> {
            val p = item.progress
            val episode = if (p.season != null && p.episode != null) "S${p.season} E${p.episode}" else null
            val leftMin = ((p.duration - p.position).takeIf { p.duration > 0 && it > 0 } ?: 0L) / 60_000L
            val left = when {
                leftMin <= 0L -> null
                leftMin >= 60L -> stringResource(R.string.cw_hours_min_left, (leftMin / 60).toInt(), (leftMin % 60).toInt())
                else -> stringResource(R.string.cw_min_left, leftMin.toInt())
            }
            p.name to listOfNotNull(episode, left).joinToString(" · ").ifBlank { null }
        }
        is ContinueWatchingItem.NextUp -> item.info.name to "S${item.info.season} E${item.info.episode} · ${stringResource(R.string.cw_next_up)}"
    }
    val isResume = item is ContinueWatchingItem.InProgress
    val playLabel = stringResource(if (isResume) R.string.cw_resume else R.string.cw_next_up)
    val sourceLine = source?.let { stringResource(R.string.home_menu_play_on, it) }
    val changeSource = stringResource(R.string.home_menu_change_source)
    val startOver = stringResource(R.string.cw_action_start_from_beginning)
    val details = stringResource(R.string.cw_action_go_to_details)
    val markWatched = stringResource(R.string.hero_mark_watched)
    val remove = stringResource(R.string.home_menu_remove_continue_watching)
    val downloadLabel = stringResource(
        if (item.season() != null) R.string.home_action_download_episode else R.string.home_action_download_movie
    )
    val download = actions.download(item)
    FranklinActionMenu(
        title = title,
        subtitle = subtitle,
        onDismiss = onDismiss,
        sections = listOf(
            buildList {
                add(FranklinMenuAction(playLabel, Icons.Rounded.PlayArrow, detail = sourceLine, onClick = { actions.resume(item) }))
                add(FranklinMenuAction(changeSource, FranklinIcons.Sliders, opensMore = true, onClick = { actions.changeSource(item) }))
                if (isResume) add(FranklinMenuAction(startOver, FranklinIcons.Refresh, onClick = { actions.startFromBeginning(item) }))
            },
            buildList {
                add(FranklinMenuAction(details, FranklinIcons.Info, onClick = { actions.details(item) }))
                if (item.canMarkWatched()) add(FranklinMenuAction(markWatched, FranklinIcons.Check, onClick = { actions.markWatched(item) }))
                if (download != null) add(FranklinMenuAction(downloadLabel, Icons.Rounded.Download, onClick = download))
            },
            listOf(FranklinMenuAction(remove, FranklinIcons.Close, destructive = true, onClick = { actions.remove(item) }))
        )
    )
}

/** Another app's Watch Next card: open it where it plays. */
@Composable
internal fun WatchNextMenu(
    program: WatchNextProgramItem,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
) {
    FranklinActionMenu(
        title = program.title,
        subtitle = program.subtitle ?: program.appLabel,
        onDismiss = onDismiss,
        sections = listOf(
            listOf(
                FranklinMenuAction(
                    stringResource(R.string.home_menu_open_app, program.appLabel),
                    Icons.Rounded.PlayArrow,
                    onClick = onOpen
                )
            )
        )
    )
}

/** A catalog poster's menu, as [HomeScreen] built it. */
@Composable
internal fun PosterMenu(model: FranklinHomeMenuModel, onDismiss: () -> Unit) {
    FranklinActionMenu(title = model.title, subtitle = model.subtitle, sections = model.sections, onDismiss = onDismiss)
}
