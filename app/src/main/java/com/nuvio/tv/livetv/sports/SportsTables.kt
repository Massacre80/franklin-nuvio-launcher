@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.nuvio.tv.livetv.sports

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.jio.franklin.ui.components.FranklinButtonGroup
import com.jio.franklin.ui.components.FranklinButtonSize
import com.jio.franklin.ui.components.FranklinConnectedButton
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.livetv.record.LiveTvNotice
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/*
 * The Tables page: your leagues across the top (the ones you follow and your teams' leagues),
 * the table of the one picked below, opened on your team. The video window stays on the right
 * (with the highlighted team's summary and what the coloured edges mean under it). OK on a team:
 * its card (where it stands, its last results and next game, Follow, Watch now).
 *
 * It opens from the top bar (🏆 Tables), or from a game page's Table panel (that league, with both
 * teams marked; Back goes back to the game).
 */

/** What the Tables page opens on: a league (null: the first of yours) and teams to mark. */
data class TableRequest(val leagueId: String?, val mark: Set<String> = emptySet())

internal val POS_W = 34.dp
private val FORM_W = 70.dp

/** A column's width: small counts narrow, so the team names have room. */
internal fun cellWidth(key: String) = when (key) {
    "gamesPlayed", "wins", "ties", "losses", "otLosses" -> 28.dp
    "pointDifferential", "points", "gamesBehind" -> 38.dp
    "winPercent", "conf" -> 44.dp
    "behind" -> 56.dp
    else -> 40.dp
}

/** Remaps ESPN zone colors to our clean semantic green/amber/red tokens (zero blue, Paper aZ4K). */
@Composable
private fun semanticZoneColor(zone: StandingsZone?): Color {
    if (zone == null) return Color.Transparent
    val colors = FranklinTheme.colors
    val l = zone.label.lowercase(Locale.ROOT)
    return when {
        l.contains("relegat") || l.contains("eliminat") -> colors.error
        l.contains("europa") || l.contains("conference") || l.contains("play-in") || l.contains("playoff") || l.contains("wild") -> colors.warning
        l.contains("champions") || l.contains("promot") || l.contains("qualif") || l.contains("title") -> colors.success
        else -> {
            val c = Color(zone.color)
            when {
                c.red > 0.65f && c.green < 0.4f -> colors.error
                c.red > 0.65f && c.green > 0.4f -> colors.warning
                else -> colors.success
            }
        }
    }
}

@Composable
internal fun TablesPage(
    viewModel: SportsViewModel,
    follows: SportsFollows,
    settings: SportsSettings,
    now: Long,
    use24h: Boolean,
    videoOn: Boolean,
    videoSlot: @Composable (Modifier) -> Unit,
    /** The top of the page: the Sports top bar (from the top bar), or the way back (from a game). */
    header: @Composable () -> Unit,
    request: TableRequest?,
    /** Put the highlight on the table when it opens (from a game page). */
    focusTable: Boolean,
    onOpen: (SportsEvent) -> Unit,
    onQuickWatch: (SportsEvent) -> Unit
) {
    val tables by viewModel.repo.standings.collectAsStateWithLifecycle()
    // Your leagues; the one asked for first when it isn't one of them.
    val leagues = remember(follows, request?.leagueId) {
        val mine = viewModel.repo.tableLeagues(follows)
        val asked = request?.leagueId?.let { SportsCatalog.league(it) }
        if (asked == null || mine.any { it.id == asked.id }) mine else listOf(asked) + mine
    }
    // Leagues found to have no table (a cup): left off the buttons.
    var none by remember { mutableStateOf(emptySet<String>()) }
    var failed by remember { mutableStateOf(emptySet<String>()) }
    val shown = leagues.filter { it.id !in none }
    var picked by remember(request?.leagueId) { mutableStateOf(request?.leagueId) }
    val leagueId = picked?.takeIf { id -> shown.any { it.id == id } } ?: shown.firstOrNull()?.id
    val table = leagueId?.let { tables[it] }

    // The picked league first, then the others (to find out which have a table).
    LaunchedEffect(leagueId) {
        val id = leagueId ?: return@LaunchedEffect
        val t = viewModel.repo.standings(id)
        if (t == null) {
            if (viewModel.repo.mayHaveTable(SportsCatalog.league(id) ?: return@LaunchedEffect)) failed = failed + id
            else none = none + id
        } else failed = failed - id
    }
    LaunchedEffect(leagues) {
        delay(400)
        for (l in leagues) {
            if (l.id == leagueId || tables[l.id] != null) continue
            if (viewModel.repo.standings(l.id) == null && !viewModel.repo.mayHaveTable(l)) none = none + l.id
        }
    }

    // Division / Conference / League, and which conference (your team's, at first).
    var view by remember(leagueId) { mutableStateOf(StandingsView.DIVISION) }
    var conference by remember(leagueId) { mutableStateOf<String?>(null) }
    val marked = remember(follows, leagueId, request) {
        val fam = leagueId?.let { SportsCatalog.teamFamily(it) }
        follows.teams.filter { fam != null && SportsCatalog.teamFamily(it.leagueId) == fam }.map { it.teamId }.toSet() +
            (if (request?.leagueId == leagueId) request?.mark.orEmpty() else emptySet())
    }
    LaunchedEffect(table?.leagueId, table?.fetchedAt) {
        val t = table ?: return@LaunchedEffect
        if (conference == null && t.hasDivisions) {
            conference = marked.firstNotNullOfOrNull { id -> t.find(id)?.first?.parent } ?: t.conferences.first()
        }
        // College: your team's conference, else the first.
        if (conference == null && t.groupTabs) {
            conference = marked.firstNotNullOfOrNull { id -> t.find(id)?.first?.let(t::tabOf) } ?: t.tabs.first()
        }
    }

    var card by remember { mutableStateOf<StandingsRow?>(null) }
    var focusedRow by remember { mutableStateOf<StandingsRow?>(null) }
    // Full-screen Team Detail Page (Paper aZFB): zero modal nesting!
    card?.let { row ->
        val lid = leagueId ?: return@let
        TeamDetailPage(
            team = viewModel.repo.teamFor(lid, row),
            row = row,
            table = table,
            backLabel = "Tables",
            viewModel = viewModel,
            follows = follows,
            settings = settings,
            now = now,
            use24h = use24h,
            onOpen = { ev -> card = null; onOpen(ev) },
            onWatch = { ev -> card = null; onQuickWatch(ev) },
            onClose = { card = null }
        )
        return
    }

    val content: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            if (shown.isEmpty()) {
                LiveText(
                    if (follows.isEmpty) "Follow a team or a league and its table shows here."
                    else "None of your leagues has a table (cups, golf, tennis and fights don't).",
                    color = SportsLook.Dim, size = 13.sp, maxLines = 3, modifier = Modifier.padding(top = 18.dp, start = 4.dp)
                )
                return@Column
            }
            // Your leagues. Coming down onto them: the one showing (not whichever is nearest).
            val leagueReqs = remember { HashMap<String, FocusRequester>() }
            fun leagueReq(id: String) = leagueReqs.getOrPut(id) { FocusRequester() }
            LazyRow(
                Modifier.fillMaxWidth()
                    .focusRestorer { leagueId?.let { leagueReq(it) } ?: FocusRequester.Default }
                    .keepFocusWhileHeld(vertical = false),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = SportsSpace.RowPad)
            ) {
                items(shown, key = { it.id }) { l ->
                    LeagueButton(l, selected = l.id == leagueId, modifier = Modifier.focusRequester(leagueReq(l.id))) { picked = l.id }
                }
            }
            if (settings.hideScores) {
                LiveText(
                    if (request == null) "Choose Show Scores in the Sports bar to see tables."
                    else "Return to Sports Hub and choose Show Scores to see tables.",
                    color = SportsLook.Dim, size = 12.sp, maxLines = 3, modifier = Modifier.padding(top = 14.dp, start = 4.dp)
                )
                return@Column
            }
            when {
                table == null && leagueId in failed -> LiveText("Couldn't get this table right now. It'll try again when you come back.", color = SportsLook.Dim, size = 12.sp, modifier = Modifier.padding(top = 14.dp, start = 4.dp))
                table == null -> LiveText("Getting the table…", color = SportsLook.Dim, size = 12.sp, modifier = Modifier.padding(top = 14.dp, start = 4.dp))
                else -> TableView(
                    table = table,
                    view = view,
                    conference = conference,
                    onView = { view = it },
                    onConference = { conference = it },
                    marked = marked,
                    followedIds = remember(follows, leagueId) {
                        val fam = leagueId?.let { SportsCatalog.teamFamily(it) }
                        follows.teams.filter { fam != null && SportsCatalog.teamFamily(it.leagueId) == fam }.map { it.teamId }.toSet()
                    },
                    focusTable = focusTable,
                    onFocusRow = { focusedRow = it },
                    onRow = { card = it },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    // Paper aZ4K: 572dp connected table on left + always-on 306dp Team Inspector & Zones Key on right.
    // Zero unrelated Live TV video hijack, zero floating bottom hint.
    Column(
        Modifier
            .fillMaxSize()
            .padding(start = SPORTS_MARGIN, end = SPORTS_MARGIN, top = SPORTS_TOP, bottom = 14.dp)
    ) {
        header()
        Spacer(Modifier.height(SportsSpace.RowGap))
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            content(Modifier.weight(1.86f).fillMaxHeight())
            Column(
                Modifier.weight(1f).fillMaxHeight().padding(top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (table != null && !settings.hideScores) {
                    val row = focusedRow?.takeIf { r -> table.find(r.id) != null }
                        ?: marked.firstNotNullOfOrNull { table.find(it)?.second }
                        ?: table.groups.firstOrNull()?.rows?.firstOrNull()
                    row?.let { TeamSummary(table, it, it.id in marked, viewModel, now, use24h) }
                    TableKey(table, view)
                }
            }
        }
    }
}

/** A league's pill above the table: monochrome graphite, pure white on focus. */
@Composable
private fun LeagueButton(league: League, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val colors = FranklinTheme.colors
    val shape = RoundedCornerShape(50)
    Row(
        modifier
            .height(SportsSpace.Control)
            .clip(shape)
            .background(
                when {
                    focused -> colors.primary
                    selected -> colors.surfaceContainerHighest
                    else -> colors.surfaceContainerLow
                }
            )
            .onFocusChanged { focused = it.isFocused; if (it.isFocused && !selected) onClick() }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(start = 5.dp, end = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LeagueMark(league, 22.dp)
        Spacer(Modifier.width(7.dp))
        Text(
            league.name,
            color = if (focused) colors.onPrimary else colors.onSurface,
            style = FranklinTheme.typography.buttonCompact,
            maxLines = 1
        )
    }
}

/** The table itself: the switches (US leagues), the column headings, and the rows. */
@Composable
private fun TableView(
    table: Standings,
    view: StandingsView,
    conference: String?,
    onView: (StandingsView) -> Unit,
    onConference: (String) -> Unit,
    marked: Set<String>,
    followedIds: Set<String>,
    focusTable: Boolean,
    onFocusRow: (StandingsRow) -> Unit,
    onRow: (StandingsRow) -> Unit,
    modifier: Modifier
) {
    val groups = remember(table, view, conference) { table.view(view, conference) }
    val merged = table.hasDivisions && view != StandingsView.DIVISION
    val lines = remember(table, view) { table.playoffLines(view) }
    val listState = rememberLazyListState()
    val markReq = remember { FocusRequester() }
    val firstReq = remember { FocusRequester() }
    // The row to open on: your team (or a marked one), else the top.
    val markKey = remember(groups, marked) {
        groups.withIndex().firstNotNullOfOrNull { (gi, g) -> g.rows.firstOrNull { it.id in marked }?.let { "$gi|" + it.id } }
    }
    // Item keys in list order, to scroll to the marked row.
    val keys = remember(groups) {
        buildList {
            groups.forEachIndexed { gi, g ->
                if (groups.size > 1 || table.hasDivisions) add("h|$gi")
                g.rows.forEach { add("$gi|" + it.id) }
            }
        }
    }
    val topBarFocusedNow by androidx.compose.runtime.rememberUpdatedState(com.nuvio.tv.LocalTopBarHasFocus.current)
    LaunchedEffect(markKey, table.leagueId) {
        val i = markKey?.let { keys.indexOf(it) } ?: -1
        if (i > 3) runCatching { listState.scrollToItem((i - 3).coerceAtLeast(0)) }
        if (focusTable) {
            delay(150)
            if (!topBarFocusedNow) {
                runCatching { (if (markKey != null) markReq else firstReq).requestFocus() }
            }
        }
    }

    Column(modifier) {
        if (table.groupTabs) {
            // College: the conferences as tabs, opening scrolled to the one showing.
            val shownName = table.tabName(conference)
            val tabState = rememberLazyListState()
            val tabReqs = remember(table.leagueId) { HashMap<String, FocusRequester>() }
            fun tabReq(name: String) = tabReqs.getOrPut(name) { FocusRequester() }
            LaunchedEffect(table.leagueId, shownName) {
                val i = table.tabs.indexOf(shownName)
                if (i >= 0 && tabState.layoutInfo.visibleItemsInfo.none { it.index == i }) runCatching { tabState.scrollToItem((i - 1).coerceAtLeast(0)) }
            }
            LazyRow(
                Modifier.fillMaxWidth().padding(top = SportsSpace.RowGap)
                    .focusRestorer { tabReq(shownName) }
                    .keepFocusWhileHeld(vertical = false),
                state = tabState,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = SportsSpace.RowPad)
            ) {
                items(table.tabs, key = { "g$it" }) { tab ->
                    DayTab(
                        table.tabLabel(tab),
                        selected = tab == shownName,
                        modifier = Modifier.focusRequester(tabReq(tab))
                    ) { onConference(tab) }
                }
            }
        }
        if (table.hasDivisions) {
            LazyRow(
                Modifier.fillMaxWidth().padding(top = SportsSpace.RowGap).keepFocusWhileHeld(vertical = false),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = SportsSpace.RowPad)
            ) {
                items(StandingsView.entries.toList(), key = { "v" + it.name }) { v ->
                    DayTab(
                        when (v) { StandingsView.DIVISION -> "Division"; StandingsView.CONFERENCE -> "Conference"; StandingsView.LEAGUE -> "League" },
                        selected = view == v
                    ) { onView(v) }
                }
                if (view != StandingsView.LEAGUE) {
                    item(key = "gap") { Spacer(Modifier.width(10.dp)) }
                    items(table.conferences, key = { "c$it" }) { c ->
                        DayTab(Standings.shortGroupName(c), selected = (conference ?: table.conferences.first()) == c) { onConference(c) }
                    }
                }
            }
        }
        val colors = FranklinTheme.colors
        val type = FranklinTheme.typography
        val showForm = table.kind != StandingsKind.RACING && groups.any { g -> g.rows.any { it.form != null } }
        val columns = if (showForm) table.columns.filter { it.key != "streak" } else table.columns
        val teamColHeading = listOfNotNull(
            if (table.kind == StandingsKind.RACING) "DRIVER" else "TEAM",
            table.season?.let { "SEASON $it" }?.uppercase(Locale.ROOT)
        ).joinToString(" · ")
        Spacer(Modifier.height(8.dp))
        // Elevated 14dp top-cap header (Paper aZ4K): TEAM · SEASON inside header cap, no "from ESPN".
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp, bottomStart = 4.dp, bottomEnd = 4.dp))
                .background(colors.surfaceContainer)
                .padding(end = 10.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("#", style = type.monoTag.copy(fontSize = 9.5.sp), color = colors.onSurfaceMuted, textAlign = TextAlign.Center, modifier = Modifier.width(POS_W))
            Text(
                teamColHeading,
                style = type.monoTag.copy(fontSize = 9.5.sp),
                color = colors.onSurfaceMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 28.dp)
            )
            columns.forEach { c ->
                Text(c.label.uppercase(Locale.ROOT), style = type.monoTag.copy(fontSize = 9.5.sp), color = colors.onSurfaceMuted, textAlign = TextAlign.End, modifier = Modifier.width(cellWidth(c.key)))
            }
            if (showForm) {
                Text("LAST 5", style = type.monoTag.copy(fontSize = 9.5.sp), color = colors.onSurfaceMuted, textAlign = TextAlign.End, modifier = Modifier.width(FORM_W + 8.dp))
            }
        }
        Spacer(Modifier.height(3.dp))
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f).keepFocusWhileHeld(horizontal = false),
            state = listState,
            contentPadding = PaddingValues(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            var first = true
            groups.forEachIndexed { gi, g ->
                if (groups.size > 1 || table.hasDivisions) {
                    item(key = "h|$gi", contentType = "group_header") {
                        Text(
                            Standings.shortGroupName(g.name).uppercase(Locale.ROOT),
                            style = type.monoTag.copy(fontSize = 10.sp),
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(start = 6.dp, top = 8.dp, bottom = 2.dp)
                        )
                    }
                }
                g.rows.forEachIndexed { i, r ->
                    val key = "$gi|" + r.id
                    val req = when {
                        key == markKey -> markReq
                        first -> firstReq
                        else -> null
                    }
                    first = false
                    val isLastInGroup = i == g.rows.lastIndex
                    item(key = key, contentType = "standings_row") {
                        StandingsLine(
                            table = table,
                            columns = columns,
                            row = r,
                            mine = r.id in followedIds,
                            marked = r.id in marked,
                            showChange = !merged,
                            showForm = showForm,
                            isBottomCap = isLastInGroup,
                            modifier = if (req != null) Modifier.focusRequester(req) else Modifier,
                            onFocus = { onFocusRow(r) },
                            onClick = { onRow(r) }
                        )
                    }
                    lines.firstOrNull { it.first == i + 1 && i + 1 < g.rows.size }?.let { (_, label) ->
                        item(key = "line|$gi|" + i, contentType = "playoff_line") { PlayoffLine(label) }
                    }
                }
            }
        }
    }
}

/** One team's line: place (and how it moved), its colour edge, logo and name, the numbers, form. */
@Composable
internal fun StandingsLine(
    table: Standings,
    columns: List<StandingsColumn>,
    row: StandingsRow,
    mine: Boolean,
    marked: Boolean,
    showChange: Boolean,
    showForm: Boolean,
    modifier: Modifier,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    /** False: shown only (the Sports page's small table beside the games), never highlighted. */
    selectable: Boolean = true,
    height: androidx.compose.ui.unit.Dp = 34.dp,
    isBottomCap: Boolean = false
) {
    var focused by remember { mutableStateOf(false) }
    val shape = if (isBottomCap) RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 14.dp, bottomEnd = 14.dp)
    else RoundedCornerShape(FranklinShapes.GroupInnerCorner)
    val colors = FranklinTheme.colors
    val type = FranklinTheme.typography
    val ink = if (focused) colors.onPrimary else colors.onSurface
    val sub = if (focused) colors.onPrimary.copy(alpha = 0.72f) else colors.onSurfaceVariant
    val team = TeamInfo(table.leagueId, row.id, row.shortName, row.name, row.abbr, null, row.color, row.altColor, row.logo)
    val zoneColor = semanticZoneColor(row.zone)
    Row(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(
                when {
                    focused -> colors.primary
                    marked -> colors.surfaceContainerHighest
                    else -> colors.surfaceContainerLow
                }
            )
            .then(
                if (selectable) Modifier
                    .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() }
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
                else Modifier
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(zoneColor))
        Row(Modifier.width(POS_W - 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Text("${row.pos}", style = type.monoValue.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium), color = sub, maxLines = 1)
            if (showChange) row.change?.let { c ->
                Text(if (c > 0) "▲" else "▼", color = if (c > 0) colors.success else colors.error, fontSize = 7.sp, maxLines = 1, modifier = Modifier.padding(start = 2.dp))
            }
        }
        TeamLogo(team, 20.dp)
        Spacer(Modifier.width(8.dp))
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(
                row.shortName,
                color = ink,
                style = type.body.copy(fontSize = 12.5.sp, fontWeight = if (marked || mine) FontWeight.SemiBold else FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (mine) {
                Text("★", color = if (focused) Color(0xFFB45309) else colors.warning, fontSize = 10.sp, maxLines = 1)
            }
            row.clincher?.let { cl ->
                Text(
                    cl,
                    color = if (cl == "e") colors.error else colors.success,
                    style = type.monoTag.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
            }
        }
        columns.forEach { c ->
            val v = row.values[c.key].orEmpty()
            val strong = c.key == "points" || (table.kind == StandingsKind.RECORD && c.key == "winPercent")
            val streakColor = if (c.key == "streak") when {
                v.startsWith("W") -> colors.success
                v.startsWith("L") -> colors.error
                else -> sub
            } else null
            Text(
                v,
                color = streakColor ?: if (strong) ink else sub,
                style = type.monoValue.copy(fontSize = if (strong) 12.sp else 11.sp, fontWeight = if (strong || streakColor != null) FontWeight.Bold else FontWeight.Medium),
                textAlign = TextAlign.End,
                maxLines = 1,
                modifier = Modifier.width(cellWidth(c.key))
            )
        }
        if (showForm) {
            Spacer(Modifier.width(8.dp))
            Row(Modifier.width(FORM_W), horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                row.form.orEmpty().takeLast(5).forEach { ch -> FormDot(ch) }
            }
        }
        Spacer(Modifier.width(10.dp))
    }
}

@Composable
private fun FormDot(ch: Char) {
    val colors = FranklinTheme.colors
    Box(
        Modifier.size(7.dp).clip(CircleShape).background(
            when (ch) { 'W' -> colors.success; 'L' -> colors.error; else -> colors.onSurfaceMuted }
        )
    )
}

/** The line under the last playoff place (and the play-in places). */
@Composable
private fun PlayoffLine(label: String) {
    val colors = FranklinTheme.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).height(1.dp).background(colors.outline))
        Text(label.uppercase(Locale.ROOT), color = colors.onSurfaceMuted, style = FranklinTheme.typography.monoTag.copy(fontSize = 8.5.sp), modifier = Modifier.padding(horizontal = 8.dp))
        Box(Modifier.weight(1f).height(1.dp).background(colors.outline))
    }
}

/** Always-on Right Team Inspector on Tables (Paper aZ4K): stats, Home/Away, Next Match & OK CTA. */
@Composable
private fun TeamSummary(table: Standings, row: StandingsRow, mine: Boolean, viewModel: SportsViewModel, now: Long, use24h: Boolean) {
    val colors = FranklinTheme.colors
    val type = FranklinTheme.typography
    val known by viewModel.known.collectAsStateWithLifecycle()
    val fam = SportsCatalog.teamFamily(table.leagueId)
    val next = remember(known, row.id, now / 60_000L) {
        known.filter { ev -> ev.state != GameState.POST && ev.sides.any { it.team.id == row.id && SportsCatalog.teamFamily(it.team.leagueId) == fam } }
            .minByOrNull { it.startMs }
    }
    val team = remember(table.leagueId, row.id) { viewModel.repo.teamFor(table.leagueId, row) }
    val leagueName = SportsCatalog.league(table.leagueId)?.name.orEmpty()
    val tiles = remember(table, row) {
        val v = row.values
        when (table.kind) {
            StandingsKind.TABLE -> listOf(
                (v["points"] ?: "–") to "PTS",
                listOfNotNull(v["wins"], v["ties"], v["losses"]).joinToString("–").ifBlank { row.record ?: "–" } to "W · D · L",
                (v["pointDifferential"] ?: "–") to "GD"
            )
            StandingsKind.HOCKEY -> listOf(
                (v["points"] ?: "–") to "PTS",
                listOfNotNull(v["wins"], v["losses"], v["otLosses"]).joinToString("–").ifBlank { "–" } to "W · L · OT",
                (row.streak ?: "–") to "STRK"
            )
            StandingsKind.RACING -> listOf(
                Standings.ordinal(row.pos) to "POS",
                (v["points"] ?: "–") to "PTS",
                (v["behind"] ?: "–") to "BEHIND"
            )
            StandingsKind.RECORD -> listOf(
                listOfNotNull(v["wins"], v["losses"]).joinToString("–").ifBlank { "–" } to "W · L",
                (v["winPercent"] ?: "–") to "PCT",
                (row.streak ?: v["gamesBehind"] ?: "–") to (if (row.streak != null) "STRK" else "GB")
            )
        }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surfaceContainerLow)
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TeamCrestWithStar(team, 36.dp, followed = mine, cutoutColor = colors.surfaceContainerLow)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(row.name, style = type.body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold), color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val where = listOfNotNull(
                        table.placeText(row.id) ?: Standings.ordinal(row.pos),
                        table.season
                    ).joinToString(" · ")
                    Text(where.ifBlank { leagueName }, style = type.caption.copy(fontSize = 11.sp), color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                row.change?.takeIf { it != 0 }?.let { c ->
                    Text(
                        if (c > 0) "▲$c" else "▼${-c}",
                        style = type.monoTag.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Bold),
                        color = if (c > 0) colors.success else colors.error
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                tiles.forEach { (value, label) ->
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.surfaceContainer)
                            .padding(vertical = 8.dp, horizontal = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(value, style = type.monoValue.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold), color = colors.onSurface, maxLines = 1)
                        Text(label, style = type.monoTag.copy(fontSize = 8.5.sp), color = colors.onSurfaceMuted, maxLines = 1)
                    }
                }
            }
        }
        if (row.home != null || row.road != null) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.outline))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Home · Away", style = type.caption.copy(fontSize = 11.sp), color = colors.onSurfaceVariant)
                Text(
                    listOfNotNull(row.home, row.road).joinToString("  ·  "),
                    style = type.monoValue.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
                    color = colors.onSurface
                )
            }
        }
        if (next != null) {
            val other = next.sides.firstOrNull { it.team.id != row.id }?.team?.name
            val home = next.sides.firstOrNull { it.team.id == row.id }?.home == true
            val matchText = (if (home) "v " else "@ ") + (other ?: next.title)
            val whenText = if (next.state == GameState.LIVE) "LIVE" + (next.status?.let { " · $it" } ?: "")
            else "${dayWord(next.startMs, now)} · ${startLabel(next, use24h)}".uppercase(Locale.ROOT)
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.outline))
            Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("NEXT MATCH", style = type.monoTag.copy(fontSize = 9.sp), color = colors.onSurfaceMuted)
                Text(matchText, style = type.body.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold), color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(whenText, style = type.monoTag.copy(fontSize = 10.sp), color = colors.onSurfaceVariant, maxLines = 1)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.outline))
        Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp)) {
            Text("Press OK for team page & squad", style = type.caption.copy(fontSize = 10.5.sp), color = colors.onSurfaceMuted)
        }
    }
}

/** Qualification Zones key (Paper aZ4K): clean green/amber/red bars, zero blue. */
@Composable
private fun TableKey(table: Standings, view: StandingsView) {
    val colors = FranklinTheme.colors
    val type = FranklinTheme.typography
    val zones = remember(table) { table.groups.flatMap { g -> g.rows.mapNotNull { it.zone } }.distinctBy { it.label } }
    val letters = remember(table) { table.groups.flatMap { g -> g.rows.mapNotNull { r -> r.clincher?.let { it to (r.clincherText ?: clinchWords(it)) } } }.distinctBy { it.first } }
    val lines = table.playoffLines(view)
    if (zones.isEmpty() && letters.isEmpty() && lines.isEmpty()) return
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surfaceContainerLow)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text("QUALIFICATION ZONES", style = type.monoTag.copy(fontSize = 9.sp), color = colors.onSurfaceMuted)
        zones.forEach { z ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(width = 4.dp, height = 12.dp).clip(RoundedCornerShape(2.dp)).background(semanticZoneColor(z)))
                Text(z.label, color = colors.onSurfaceVariant, style = type.caption.copy(fontSize = 11.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        letters.forEach { (l, words) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(l, color = if (l == "e") colors.error else colors.success, style = type.monoTag.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Bold), modifier = Modifier.width(14.dp))
                Text(words, color = colors.onSurfaceVariant, style = type.caption.copy(fontSize = 11.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (lines.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(width = 14.dp, height = 1.dp).background(colors.outlineStrong))
                Text(lines.joinToString(" · ") { "${it.second} after ${Standings.ordinal(it.first)}" }, color = colors.onSurfaceVariant, style = type.caption.copy(fontSize = 11.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private fun clinchWords(l: String): String = when (l) {
    "x" -> "Clinched a playoff place"
    "y" -> "Clinched the division"
    "z" -> "Clinched first in the conference"
    "*" -> "Clinched first in the league"
    "e" -> "Out of the playoffs"
    "p" -> "Clinched the Presidents' Trophy"
    else -> "Clinched"
}

// ------------------------------------------------------------------ full-screen team detail page (Paper aZFB)

/**
 * Full-screen Team Detail Page (Paper aZFB):
 *  - Single top header row: [ ‹ Tables ] + connected [ Overview | Matches | Squad ] on left,
 *    amber [ ★ Following ] pill on far right.
 *  - Overview: Live hero ONLY when live != null; otherwise left column shows Coming up + Recent
 *    using the exact shared All Events cards (UpcomingRow + GameCard); right column shows
 *    Team & Season Card + 5-row League Table snapshot.
 *  - Matches: Full upcoming + finished season schedule using the exact shared cards.
 *  - Squad: Position-grouped roster on left with focused PlayerProfile live in right column.
 */
@Composable
internal fun TeamDetailPage(
    team: TeamInfo,
    row: StandingsRow?,
    table: Standings?,
    backLabel: String = "Tables",
    viewModel: SportsViewModel,
    follows: SportsFollows,
    settings: SportsSettings,
    now: Long,
    use24h: Boolean,
    onOpen: (SportsEvent) -> Unit,
    onWatch: (SportsEvent) -> Unit,
    onClose: () -> Unit
) {
    BackHandler { onClose() }
    val colors = FranklinTheme.colors
    val type = FranklinTheme.typography
    val matches by viewModel.matches.collectAsStateWithLifecycle()
    var games by remember(team.key) { mutableStateOf<List<SportsEvent>?>(null) }
    var roster by remember(team.key) { mutableStateOf<Roster?>(null) }
    val tables by viewModel.repo.standings.collectAsStateWithLifecycle()
    LaunchedEffect(team.key) {
        games = runCatching { viewModel.repo.teamGames(team) }.getOrDefault(emptyList())
    }
    LaunchedEffect(team.key) { roster = viewModel.repo.teamPlayers(team) }
    LaunchedEffect(team.leagueId, row) {
        if (row == null && table == null) runCatching { viewModel.repo.standings(team.leagueId) }
    }
    val t = table ?: tables[team.leagueId]
    val r = row ?: t?.find(team.id)?.second
    val hide = settings.hideScores
    val list = games.orEmpty()
    val live = remember(list) { list.firstOrNull { it.state == GameState.LIVE } }
    val upcoming = remember(list) { list.filter { it.state == GameState.PRE }.sortedBy { it.startMs } }
    val finished = remember(list) { list.filter { it.state == GameState.POST }.sortedByDescending { it.startMs } }
    val following = follows.followsTeam(team.leagueId, team.id)

    var tab by remember(team.key) { mutableStateOf("overview") }
    var focusedPlayer by remember(team.key) { mutableStateOf<Player?>(null) }
    val firstFocus = remember(team.key) { FocusRequester() }
    LaunchedEffect(team.key, tab, games != null) {
        delay(90)
        runCatching { firstFocus.requestFocus() }
    }

    val dateFmt = remember { SimpleDateFormat("d MMM", Locale.getDefault()) }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.surface)
            .padding(start = SPORTS_MARGIN, end = SPORTS_MARGIN, top = SPORTS_TOP, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Single 34dp header line (Paper aZFB): ‹ Tables + [ Overview | Matches | Squad ] on left, ★ Following on right.
        Row(
            Modifier.fillMaxWidth().height(34.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FranklinConnectedButton(
                    text = "‹ $backLabel",
                    position = FranklinShapes.GroupPosition.Single,
                    selected = false,
                    size = FranklinButtonSize.Compact,
                    onClick = onClose
                )
                val tabList = buildList {
                    add("overview" to "Overview")
                    add("matches" to "Matches")
                    if (roster != null) add("squad" to "Squad")
                }
                FranklinButtonGroup {
                    tabList.forEachIndexed { i, (key, label) ->
                        FranklinConnectedButton(
                            text = label,
                            position = FranklinShapes.groupPosition(i, tabList.size),
                            selected = tab == key,
                            size = FranklinButtonSize.Compact,
                            onClick = { tab = key }
                        )
                    }
                }
            }
            // Amber ★ Following pill on far right of same header line (matches Paper FHN-0 & aZFB).
            var followFocused by remember { mutableStateOf(false) }
            val followBg = when {
                followFocused -> colors.primary
                following -> colors.warningSurface
                else -> colors.surfaceContainerLow
            }
            val followFg = when {
                followFocused -> colors.onPrimary
                following -> colors.warning
                else -> colors.onSurface
            }
            Row(
                Modifier
                    .height(34.dp)
                    .clip(RoundedCornerShape(17.dp))
                    .background(followBg)
                    .onFocusChanged { followFocused = it.isFocused }
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        viewModel.repo.toggleTeam(team)
                    }
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(if (following) "★" else "☆", color = followFg, fontSize = 12.sp, maxLines = 1)
                Text(
                    if (following) "Following" else "Follow",
                    color = followFg,
                    style = type.buttonCompact,
                    maxLines = 1
                )
            }
        }

        // Body content per selected tab.
        when (tab) {
            "squad" -> {
                val ros = roster
                if (ros == null) {
                    Text("No squad list available for this team.", style = type.body, color = colors.onSurfaceVariant)
                } else {
                    val groups = remember(ros) { SportsPlayers.grouped(ros.players) }
                    val activePlayer = focusedPlayer ?: groups.firstOrNull()?.second?.firstOrNull()
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        LazyColumn(
                            Modifier.weight(1.44f).fillMaxHeight().keepFocusWhileHeld(horizontal = false),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                            contentPadding = PaddingValues(bottom = 16.dp)
                        ) {
                            var firstUsed = false
                            groups.forEach { (pos, players) ->
                                item(key = "sh:$pos", contentType = "squad_header") {
                                    Text(
                                        pos.uppercase(Locale.ROOT),
                                        style = type.monoTag.copy(fontSize = 10.sp),
                                        color = colors.onSurfaceMuted,
                                        modifier = Modifier.padding(start = 6.dp, top = 8.dp, bottom = 4.dp)
                                    )
                                }
                                itemsIndexed(players, key = { _, p -> "sp:$pos:${p.id}:${p.name}" }, contentType = { _, _ -> "squad_row" }) { i, p ->
                                    var rowFocused by remember { mutableStateOf(false) }
                                    val shape = FranklinShapes.groupedRow(FranklinShapes.groupPosition(i, players.size))
                                    val mod = if (!firstUsed) { firstUsed = true; Modifier.focusRequester(firstFocus) } else Modifier
                                    Row(
                                        mod
                                            .fillMaxWidth()
                                            .clip(shape)
                                            .background(if (rowFocused) colors.primary else colors.surfaceContainerLow)
                                            .onFocusChanged {
                                                rowFocused = it.isFocused
                                                if (it.isFocused) focusedPlayer = p
                                            }
                                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                                focusedPlayer = p
                                            }
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        val rowInk = if (rowFocused) colors.onPrimary else colors.onSurface
                                        val rowDim = if (rowFocused) colors.onPrimary.copy(alpha = 0.7f) else colors.onSurfaceVariant
                                        Text(
                                            p.number.orEmpty().ifBlank { "–" },
                                            style = type.monoValue.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                                            color = rowDim,
                                            textAlign = TextAlign.End,
                                            modifier = Modifier.width(24.dp)
                                        )
                                        Text(
                                            p.name,
                                            style = type.body.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                                            color = rowInk,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        p.country?.let {
                                            Text(it, style = type.caption.copy(fontSize = 10.5.sp), color = rowDim, maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                        Column(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(20.dp))
                                .background(colors.surfaceContainerLow)
                                .padding(16.dp)
                        ) {
                            if (activePlayer != null) {
                                PlayerProfile(activePlayer, team)
                            } else {
                                Text("Select a player to inspect.", style = type.caption, color = colors.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            "matches" -> {
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    TeamMatchesColumn(
                        team = team,
                        live = live,
                        upcoming = upcoming,
                        finished = finished,
                        matches = matches,
                        follows = follows,
                        hide = hide,
                        now = now,
                        use24h = use24h,
                        dateFmt = dateFmt,
                        firstFocus = firstFocus,
                        loading = games == null,
                        onOpen = onOpen,
                        onWatch = onWatch,
                        modifier = Modifier.weight(1.44f).fillMaxHeight()
                    )
                    TeamContextColumn(
                        team = team,
                        table = t,
                        row = r,
                        following = following,
                        hide = hide,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
            }
            else -> {
                // Overview (Paper aZFB): Live Hero ONLY when live != null; otherwise shared Coming up + Recent cards.
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    TeamMatchesColumn(
                        team = team,
                        live = live,
                        upcoming = upcoming.take(3),
                        finished = finished.take(5),
                        matches = matches,
                        follows = follows,
                        hide = hide,
                        now = now,
                        use24h = use24h,
                        dateFmt = dateFmt,
                        firstFocus = firstFocus,
                        loading = games == null,
                        onOpen = onOpen,
                        onWatch = onWatch,
                        modifier = Modifier.weight(1.44f).fillMaxHeight()
                    )
                    TeamContextColumn(
                        team = team,
                        table = t,
                        row = r,
                        following = following,
                        hide = hide,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
            }
        }
    }
}

@Composable
private fun TeamMatchesColumn(
    team: TeamInfo,
    live: SportsEvent?,
    upcoming: List<SportsEvent>,
    finished: List<SportsEvent>,
    matches: Map<String, List<ChannelMatch>>,
    follows: SportsFollows,
    hide: Boolean,
    now: Long,
    use24h: Boolean,
    dateFmt: SimpleDateFormat,
    firstFocus: FocusRequester,
    loading: Boolean,
    onOpen: (SportsEvent) -> Unit,
    onWatch: (SportsEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FranklinTheme.colors
    val type = FranklinTheme.typography
    LazyColumn(
        modifier = modifier.keepFocusWhileHeld(horizontal = false),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        contentPadding = PaddingValues(bottom = 14.dp)
    ) {
        if (loading) {
            item(key = "tm_loading", contentType = "loading") {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    com.jio.franklin.ui.components.FranklinSpinner()
                    Text("Getting schedule…", style = type.caption, color = colors.onSurfaceVariant)
                }
            }
            return@LazyColumn
        }
        var firstUsed = false
        fun firstMod(): Modifier = if (!firstUsed) { firstUsed = true; Modifier.focusRequester(firstFocus) } else Modifier

        // Live match appears at top ONLY when team is playing live right now!
        if (live != null) {
            item(key = "tm_live_hdr", contentType = "section_header") {
                SectionHeader("LIVE NOW", live = true, count = 1, top = 0.dp, bottom = 4.dp)
            }
            item(key = "tm_live_${live.id}", contentType = "game_card") {
                GameCard(
                    ev = live,
                    follows = follows,
                    now = now,
                    use24h = use24h,
                    hideScores = hide,
                    playing = false,
                    channelCount = matches[live.id].orEmpty().size,
                    shape = RoundedCornerShape(20.dp),
                    modifier = firstMod(),
                    onClick = { onOpen(live) },
                    onLongClick = { onWatch(live) }
                )
            }
        }
        if (upcoming.isNotEmpty()) {
            item(key = "tm_up_hdr", contentType = "section_header") {
                SectionHeader("Coming up", count = upcoming.size, top = if (live != null) 10.dp else 0.dp, bottom = 4.dp)
            }
            itemsIndexed(upcoming, key = { _, ev -> "tm_up_${ev.id}" }, contentType = { _, _ -> "upcoming_card" }) { i, ev ->
                val ms = matches[ev.id].orEmpty()
                val shape = FranklinShapes.groupedRow(FranklinShapes.groupPosition(i, upcoming.size))
                UpcomingRow(
                    ev = ev,
                    channel = ms.firstOrNull()?.channel?.name ?: ev.broadcasts.firstOrNull(),
                    channelCount = ms.size,
                    follows = follows,
                    reminded = follows.reminders.any { it.eventId == ev.id },
                    use24h = use24h,
                    playing = false,
                    shape = shape,
                    showDate = true,
                    showFollowStar = false,
                    modifier = if (i == 0) firstMod() else Modifier,
                    onClick = { onOpen(ev) },
                    onLongClick = { onWatch(ev) }
                )
            }
        }
        if (finished.isNotEmpty() && !hide) {
            item(key = "tm_fin_hdr", contentType = "section_header") {
                Row(
                    Modifier.fillMaxWidth().padding(top = if (live != null || upcoming.isNotEmpty()) 12.dp else 0.dp, bottom = 4.dp, start = 4.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Recent", style = type.body.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold), color = colors.onSurface)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            finished.take(5).reversed().forEach { ev ->
                                val us = ev.sides.firstOrNull { it.team.id == team.id }
                                val them = ev.sides.firstOrNull { it.team.id != team.id }
                                resultOf(us, them)?.let { FormDot(it) }
                            }
                        }
                        Text("LAST ${finished.size.coerceAtMost(5)}", style = type.monoTag.copy(fontSize = 10.sp), color = colors.onSurfaceMuted)
                    }
                }
            }
            itemsIndexed(finished, key = { _, ev -> "tm_fin_${ev.id}" }, contentType = { _, _ -> "finished_card" }) { i, ev ->
                val us = ev.sides.firstOrNull { it.team.id == team.id }
                val them = ev.sides.firstOrNull { it.team.id != team.id }
                val shape = FranklinShapes.groupedRow(FranklinShapes.groupPosition(i, finished.size))
                GameCard(
                    ev = ev,
                    follows = follows,
                    now = now,
                    use24h = use24h,
                    hideScores = hide,
                    playing = false,
                    shape = shape,
                    dateTag = dateFmt.format(Date(ev.startMs)),
                    resultBadge = resultOf(us, them),
                    modifier = if (i == 0) firstMod() else Modifier,
                    onClick = { onOpen(ev) },
                    onLongClick = { onOpen(ev) }
                )
            }
        }
        if (live == null && upcoming.isEmpty() && (finished.isEmpty() || hide)) {
            item(key = "tm_empty", contentType = "empty") {
                Text("No scheduled matches found for ${team.name} right now.", style = type.caption, color = colors.onSurfaceVariant, modifier = Modifier.padding(8.dp))
            }
        }
    }
}

@Composable
private fun TeamContextColumn(
    team: TeamInfo,
    table: Standings?,
    row: StandingsRow?,
    following: Boolean,
    hide: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = FranklinTheme.colors
    val type = FranklinTheme.typography
    val leagueName = SportsCatalog.league(team.leagueId)?.name.orEmpty()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Right top: Team & Season Card (Paper aZFB).
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(colors.surfaceContainerLow)
        ) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TeamCrestWithStar(team, 38.dp, followed = following, cutoutColor = colors.surfaceContainerLow)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            team.fullName.ifBlank { team.name },
                            style = type.body.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                            color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        val where = listOfNotNull(
                            if (hide) null else table?.placeText(team.id),
                            if (hide) leagueName else table?.season
                        ).distinct().joinToString(" · ").ifBlank { leagueName }
                        if (where.isNotBlank()) {
                            Text(where, style = type.caption.copy(fontSize = 11.sp), color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (!hide) {
                        row?.change?.takeIf { it != 0 }?.let { c ->
                            Text(
                                if (c > 0) "▲$c" else "▼${-c}",
                                style = type.monoTag.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                                color = if (c > 0) colors.success else colors.error
                            )
                        }
                    }
                }
                if (table != null && row != null && !hide) {
                    val v = row.values
                    val tiles = when (table.kind) {
                        StandingsKind.TABLE -> listOf(
                            (v["points"] ?: "–") to "PTS",
                            listOfNotNull(v["wins"], v["ties"], v["losses"]).joinToString("–").ifBlank { row.record ?: "–" } to "W · D · L",
                            (v["pointDifferential"] ?: "–") to "GD"
                        )
                        StandingsKind.HOCKEY -> listOf(
                            (v["points"] ?: "–") to "PTS",
                            listOfNotNull(v["wins"], v["losses"], v["otLosses"]).joinToString("–").ifBlank { "–" } to "W · L · OT",
                            (row.streak ?: "–") to "STRK"
                        )
                        StandingsKind.RACING -> listOf(
                            Standings.ordinal(row.pos) to "POS",
                            (v["points"] ?: "–") to "PTS",
                            (v["behind"] ?: "–") to "BEHIND"
                        )
                        StandingsKind.RECORD -> listOf(
                            listOfNotNull(v["wins"], v["losses"]).joinToString("–").ifBlank { "–" } to "W · L",
                            (v["winPercent"] ?: "–") to "PCT",
                            (row.streak ?: v["gamesBehind"] ?: "–") to (if (row.streak != null) "STRK" else "GB")
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        tiles.forEach { (valStr, lbl) ->
                            Column(
                                Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(colors.surfaceContainer)
                                    .padding(vertical = 8.dp, horizontal = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(valStr, style = type.monoValue.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold), color = colors.onSurface, maxLines = 1)
                                Text(lbl, style = type.monoTag.copy(fontSize = 8.5.sp), color = colors.onSurfaceMuted, maxLines = 1)
                            }
                        }
                    }
                }
            }
            if (!hide && (row?.home != null || row?.road != null)) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(colors.outline))
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Home · Away", style = type.caption.copy(fontSize = 11.sp), color = colors.onSurfaceVariant)
                    Text(
                        listOfNotNull(row?.home, row?.road).joinToString("  ·  "),
                        style = type.monoValue.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
                        color = colors.onSurface
                    )
                }
            }
        }

        // Right bottom: 5-row connected League Table snapshot centered around this team (Paper aZFB).
        if (table != null && !hide) {
            val group = remember(table, team.id) {
                table.groups.firstOrNull { g -> g.rows.any { it.id == team.id } } ?: table.groups.firstOrNull()
            }
            val slice = remember(group, team.id) {
                val rows = group?.rows.orEmpty()
                if (rows.size <= 5) rows
                else {
                    val idx = rows.indexOfFirst { it.id == team.id }.coerceAtLeast(0)
                    val start = (idx - 2).coerceIn(0, (rows.size - 5).coerceAtLeast(0))
                    rows.subList(start, start + 5)
                }
            }
            val snapCols = remember(table) {
                val keys = when (table.kind) {
                    StandingsKind.TABLE -> listOf("gamesPlayed", "pointDifferential", "points")
                    StandingsKind.HOCKEY -> listOf("gamesPlayed", "wins", "points")
                    else -> table.columns.takeLast(3).map { it.key }
                }
                keys.mapNotNull { k -> table.columns.firstOrNull { it.key == k } }.ifEmpty { table.columns.takeLast(3) }
            }
            if (slice.isNotEmpty()) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp, bottomStart = 4.dp, bottomEnd = 4.dp))
                            .background(colors.surfaceContainer)
                            .padding(end = 10.dp, top = 7.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("#", style = type.monoTag.copy(fontSize = 9.5.sp), color = colors.onSurfaceMuted, textAlign = TextAlign.Center, modifier = Modifier.width(POS_W))
                        Text(
                            leagueName.uppercase(Locale.ROOT).ifBlank { "TABLE" },
                            style = type.monoTag.copy(fontSize = 9.5.sp),
                            color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        snapCols.forEach { c ->
                            Text(c.label.uppercase(Locale.ROOT), style = type.monoTag.copy(fontSize = 9.5.sp), color = colors.onSurfaceMuted, textAlign = TextAlign.End, modifier = Modifier.width(cellWidth(c.key)))
                        }
                    }
                    slice.forEachIndexed { idx, sr ->
                        StandingsLine(
                            table = table,
                            columns = snapCols,
                            row = sr,
                            mine = false,
                            marked = sr.id == team.id,
                            showChange = false,
                            showForm = false,
                            modifier = Modifier,
                            onFocus = {},
                            onClick = {},
                            selectable = false,
                            height = 32.dp,
                            isBottomCap = idx == slice.lastIndex
                        )
                    }
                }
            }
        }
    }
}

/** Opens the full-screen TeamDetailPage when invoked from GamePage (replaces legacy 560dp modal popup). */
@Composable
internal fun TeamCard(
    team: TeamInfo,
    row: StandingsRow?,
    table: Standings?,
    viewModel: SportsViewModel,
    follows: SportsFollows,
    settings: SportsSettings,
    now: Long,
    use24h: Boolean,
    onOpen: (SportsEvent) -> Unit,
    onWatch: (SportsEvent) -> Unit,
    onDismiss: () -> Unit
) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        TeamDetailPage(
            team = team,
            row = row,
            table = table,
            backLabel = "Match",
            viewModel = viewModel,
            follows = follows,
            settings = settings,
            now = now,
            use24h = use24h,
            onOpen = onOpen,
            onWatch = onWatch,
            onClose = onDismiss
        )
    }
}

private fun resultOf(us: Side?, them: Side?): Char? {
    if (us != null && them != null) {
        if (us.winner) return 'W'
        if (them.winner) return 'L'
    }
    val a = us?.score?.substringBefore("/")?.trim()?.toDoubleOrNull() ?: return null
    val b = them?.score?.substringBefore("/")?.trim()?.toDoubleOrNull() ?: return null
    return if (a > b) 'W' else if (a < b) 'L' else 'D'
}

/** A player's photo (initials when there isn't one), the facts we have and a short bio. */
@Composable
internal fun PlayerProfile(p: Player, team: TeamInfo, photo: String? = p.smallPhoto()) {
    val colors = FranklinTheme.colors
    val type = FranklinTheme.typography
    val c = bandColor(teamColor(team))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(84.dp).clip(CircleShape).background(c), contentAlignment = Alignment.Center) {
            Text(p.initials(), style = type.screenTitle, color = Color.White)
            photo?.let { AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter, modifier = Modifier.size(84.dp)) }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                (p.number?.let { "#$it  " }.orEmpty()) + p.name,
                style = type.headline, color = colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            Text(
                listOfNotNull(p.position, team.fullName.ifBlank { team.name }).joinToString(" · "),
                style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.onSurfaceVariant, maxLines = 1
            )
            val facts = listOfNotNull(
                p.country, p.age()?.let { "Age $it" }, p.height?.let { "Height $it" }, p.weight?.let { "Weight $it" }, p.side
            )
            if (facts.isNotEmpty()) {
                Text(facts.joinToString(" · "), style = type.caption, color = colors.onSurfaceMuted, maxLines = 2)
            }
        }
    }
    p.bio?.let {
        Spacer(Modifier.height(12.dp))
        Text(it, style = type.body.copy(fontSize = 12.sp, lineHeight = 17.sp), color = colors.onSurfaceVariant, maxLines = 8, overflow = TextOverflow.Ellipsis)
    }
}

/** A clean monochrome focus frame for selectable team targets on the Game Page. */
@Composable
internal fun Modifier.teamSelectable(onClick: () -> Unit): Modifier {
    var focused by remember { mutableStateOf(false) }
    val colors = FranklinTheme.colors
    return this
        .onFocusChanged { focused = it.isFocused }
        .then(if (focused) Modifier.border(2.dp, colors.primary, RoundedCornerShape(10.dp)) else Modifier)
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
}
