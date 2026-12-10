package com.nuvio.tv.livetv.sports

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import com.jio.franklin.ui.theme.FranklinTheme
import com.nuvio.tv.livetv.model.EpgProgram
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.record.LiveTvNotice
import com.nuvio.tv.livetv.sports.SportsCatalog.hasWord
import com.nuvio.tv.livetv.ui.ChannelLogo
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A league's (or a sport's) own channel: NFL Network, NBA TV, Golf Channel… [words] are what its
 * name says (lowercase, as [SportsCatalog.norm] writes them); a name with any of [not] is another
 * channel (RedZone isn't NFL Network).
 */
internal class LeagueNetwork(
    val id: String,
    val sport: String,
    val name: String,
    val mark: String,
    val color: Long,
    val words: List<String>,
    val not: List<String> = emptyList()
)

/** A network on the page: the channel it plays on now, and the other copies of it you have. */
internal class NetworkTile(
    val network: LeagueNetwork,
    val lead: LiveChannel?,
    val others: List<LiveChannel>,
    val picked: Boolean
)

internal object LeagueNetworks {
    /** Major sports networks across Cricket, Football, Motorsport, US & multi-sport leagues. */
    val all: List<LeagueNetwork> = listOf(
        LeagueNetwork("sky_cricket", "CRICKET", "Sky Sports Cricket", "SSC", 0xFF272930, listOf("sky sports cricket", "sky cricket")),
        LeagueNetwork("fox_cricket", "CRICKET", "Fox Cricket", "FOX", 0xFF272930, listOf("fox cricket")),
        LeagueNetwork("willow", "CRICKET", "Willow Cricket", "WIL", 0xFF272930, listOf("willow", "willow hd", "willow xtra")),
        LeagueNetwork("star_sports", "CRICKET", "Star Sports", "STR", 0xFF272930, listOf("star sports 1", "star sports")),
        LeagueNetwork("sky_pl", "FOOTBALL", "Sky Sports PL", "SPL", 0xFF272930, listOf("sky sports premier league", "sky sports pl")),
        LeagueNetwork("sky_fb", "FOOTBALL", "Sky Sports Football", "SFB", 0xFF272930, listOf("sky sports football")),
        LeagueNetwork("tnt_sports", "FOOTBALL", "TNT Sports", "TNT", 0xFF272930, listOf("tnt sports 1", "tnt sports")),
        LeagueNetwork("bein", "FOOTBALL", "beIN Sports", "BEI", 0xFF272930, listOf("bein sports 1", "bein sports")),
        LeagueNetwork("laliga", "FOOTBALL", "LaLiga TV", "LL", 0xFF272930, listOf("laliga tv", "la liga tv")),
        LeagueNetwork("ligue1", "FOOTBALL", "Ligue 1+", "L1", 0xFF272930, listOf("ligue 1 plus")),
        LeagueNetwork("sky_f1", "MOTORSPORT", "Sky Sports F1", "F1", 0xFF272930, listOf("sky sports f1")),
        LeagueNetwork("nfl", "AMERICAN FOOTBALL", "NFL Network", "NFL", 0xFF272930, listOf("nfl network"), listOf("redzone", "red zone")),
        LeagueNetwork("redzone", "AMERICAN FOOTBALL", "NFL RedZone", "RZ", 0xFF272930, listOf("redzone", "red zone")),
        LeagueNetwork("nbatv", "BASKETBALL", "NBA TV", "NBA", 0xFF272930, listOf("nba tv"), listOf("canada")),
        LeagueNetwork("nbatvca", "BASKETBALL", "NBA TV Canada", "NBA", 0xFF272930, listOf("nba tv canada")),
        LeagueNetwork("mlb", "BASEBALL", "MLB Network", "MLB", 0xFF272930, listOf("mlb network"), listOf("strike zone")),
        LeagueNetwork("strikezone", "BASEBALL", "MLB Strike Zone", "SZ", 0xFF272930, listOf("strike zone")),
        LeagueNetwork("nhl", "HOCKEY", "NHL Network", "NHL", 0xFF272930, listOf("nhl network")),
        LeagueNetwork("golf", "GOLF", "Golf Channel", "GC", 0xFF272930, listOf("golf channel", "sky sports golf")),
        LeagueNetwork("tennis", "TENNIS", "Tennis Channel", "TC", 0xFF272930, listOf("tennis channel", "sky sports tennis")),
        LeagueNetwork("espn", "MULTI-SPORT", "ESPN", "ESP", 0xFF272930, listOf("espn", "espn hd"), listOf("espn2", "espn 2", "espnu", "espn news")),
        LeagueNetwork("dazn", "MULTI-SPORT", "DAZN", "DZN", 0xFF272930, listOf("dazn 1", "dazn"))
    )

    /** Names that are a replay or an archive of the channel, not the channel. */
    private val NOT_THE_CHANNEL = listOf("replay", "replays", "24 7", "classic", "vault", "encore", "highlights")

    /**
     * Which of [channels] are each network: by the channel's name only (never the guide), so this
     * is cheap and only needs doing again when the channel list changes.
     */
    fun find(channels: List<LiveChannel>): Map<String, List<LiveChannel>> {
        val out = LinkedHashMap<String, MutableList<LiveChannel>>()
        for (ch in channels) {
            if (SportsMatcher.isBanner(ch.name)) continue
            val n = SportsCatalog.norm(ch.name.replace("+", " plus "))
            for (net in all) {
                if (net.words.none { hasWord(n, it) }) continue
                if (net.not.any { hasWord(n, it) } || NOT_THE_CHANNEL.any { hasWord(n, it) }) continue
                out.getOrPut(net.id) { ArrayList() } += ch
            }
        }
        return out
    }

    /**
     * Every network as a tile. The channel you picked leads; otherwise the best of what was found
     * (your region and groups first, then the better picture). "Channels from" narrows the copies
     * when that leaves something.
     */
    fun tiles(found: Map<String, List<LiveChannel>>, settings: SportsSettings, byKey: Map<String, LiveChannel>): List<NetworkTile> {
        val rank = SportsMatcher.preferenceRank(settings)
        return all.map { net ->
            var list = found[net.id].orEmpty()
            if (settings.channelRegion.isNotBlank()) {
                val inRegion = list.filter { ChannelRegions.includes(it, settings.channelRegion) }
                if (inRegion.isNotEmpty()) list = inRegion
            }
            val sorted = list.sortedWith(compareByDescending<LiveChannel> { rank(it) }.thenByDescending { quality(it) })
            val pick = settings.leagueNetworkChannels[net.id]?.let { byKey[it] }
            val lead = pick ?: sorted.firstOrNull()
            NetworkTile(net, lead, sorted.filter { it.key != lead?.key }, pick != null)
        }
    }

    private fun quality(ch: LiveChannel): Int {
        val n = SportsCatalog.norm(ch.name)
        return when {
            hasWord(n, "4k") || hasWord(n, "uhd") -> 4
            hasWord(n, "fhd") || hasWord(n, "1080") || hasWord(n, "1080p") -> 3
            hasWord(n, "sd") || hasWord(n, "480") || hasWord(n, "576") -> 1
            else -> 2
        }
    }
}

/** What a tile says under the name: the show on now (live = true), what's next, or that there's no guide. */
private fun tileLine(p: Pair<EpgProgram?, EpgProgram?>?, now: Long, use24h: Boolean): Pair<String, Boolean> {
    val cur = p?.first
    val next = p?.second
    return when {
        cur != null -> cur.title to true
        next != null -> {
            val dayKey = SimpleDateFormat("yyyyMMdd", Locale.US)
            val today = dayKey.format(Date(now)) == dayKey.format(Date(next.startMs))
            val day = if (today) "" else SimpleDateFormat("EEE", Locale.getDefault()).format(Date(next.startMs)) + " "
            "Next: $day${clock(next.startMs, use24h)}" to false
        }
        else -> "No guide info" to false
    }
}

/**
 * League Networks: each league's own channel in one place. OK plays it in the video window (OK
 * again: full screen); hold OK for the other copies, a different channel, or back to automatic.
 * A network that isn't found still has its tile: OK picks the channel by hand.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LeagueNetworksPage(
    viewModel: SportsViewModel,
    settings: SportsSettings,
    now: Long,
    use24h: Boolean,
    videoOn: Boolean,
    videoSlot: @Composable (Modifier) -> Unit,
    playingKey: String?,
    /** The Sports top bar's buttons (the same row every Sports page has). */
    header: @Composable () -> Unit,
    onWatchFull: (LiveChannel) -> Unit
) {
    val found by viewModel.repo.leagueNetworks.collectAsStateWithLifecycle()
    val byKey = remember(found, settings.leagueNetworkChannels) {
        val wanted = settings.leagueNetworkChannels.values.toSet()
        if (wanted.isEmpty()) emptyMap<String, LiveChannel>() else viewModel.repo.channelsForPicker().filter { it.key in wanted }.associateBy { it.key }
    }
    val tiles = remember(found, settings, byKey) { LeagueNetworks.tiles(found, settings, byKey) }

    // What's on now / next, for the channel each tile plays (a few times an hour is plenty).
    val leadKeys = remember(tiles) { tiles.mapNotNull { it.lead?.key }.toSet() }
    var guide by remember { mutableStateOf<Map<String, Pair<EpgProgram?, EpgProgram?>>>(emptyMap()) }
    LaunchedEffect(leadKeys, now / 300_000L) { guide = viewModel.repo.nowAndNext(leadKeys) }

    // A tile's menu, the pick-by-hand list for a sport with nothing found, and the channel picker.
    var menuFor by remember { mutableStateOf<NetworkTile?>(null) }
    var chooseFrom by remember { mutableStateOf<List<LeagueNetwork>?>(null) }
    var pickFor by remember { mutableStateOf<LeagueNetwork?>(null) }

    menuFor?.let { t -> NetworkMenu(t, viewModel, onWatchFull = onWatchFull, onDismiss = { menuFor = null }) }
    chooseFrom?.let { list ->
        val first = remember { FocusRequester() }
        SportsDialog(onDismiss = { chooseFrom = null }, width = 460.dp) {
            LiveText("Choose a channel for…", size = 18.sp, weight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            list.forEachIndexed { i, net ->
                SportsMenuRow(net.name, if (i == 0) Modifier.focusRequester(first) else Modifier) { chooseFrom = null; pickFor = net }
            }
        }
        LaunchedEffect(Unit) { delay(80); runCatching { first.requestFocus() } }
    }
    pickFor?.let { net ->
        ChannelPickerDialog(
            title = "Pick the channel for ${net.name}",
            initial = net.name,
            viewModel = viewModel,
            onPick = { ch ->
                viewModel.repo.pickLeagueNetwork(net.id, ch.key)
                LiveTvNotice.show("Saved: ${net.name} uses ${ch.name}")
                pickFor = null
            },
            onDismiss = { pickFor = null }
        )
    }

    val columns = if (videoOn) 2 else 3
    val playingTile = tiles.firstOrNull { t -> playingKey != null && (t.lead?.key == playingKey || t.others.any { it.key == playingKey }) }
    val matchedTiles = remember(tiles) { tiles.filter { it.lead != null } }
    val missingTiles = remember(tiles) { tiles.filter { it.lead == null } }
    var focusedTile by remember { mutableStateOf<NetworkTile?>(null) }
    val inspected = focusedTile ?: playingTile ?: matchedTiles.firstOrNull()

    fun playTile(t: NetworkTile) {
        val lead = t.lead
        when {
            lead == null -> pickFor = t.network
            !videoOn || playingKey == lead.key -> onWatchFull(lead)
            else -> viewModel.playChannelHere(lead)
        }
    }

    val colors = FranklinTheme.colors
    val type = FranklinTheme.typography

    val list: @Composable (Modifier) -> Unit = { m ->
        LazyColumn(
            m.fillMaxWidth().keepFocusWhileHeld(horizontal = false),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 16.dp)
        ) {
            if (matchedTiles.isEmpty()) {
                item(key = "no_matched", contentType = "empty") {
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(colors.surfaceContainerLow).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("No sports networks matched automatically", style = type.body.copy(fontWeight = FontWeight.SemiBold), color = colors.onSurface)
                        Text("Select any network below to assign a channel from your playlists.", style = type.caption, color = colors.onSurfaceVariant)
                    }
                }
            }
            val bySport = matchedTiles.groupBy { it.network.sport }
            bySport.forEach { (sport, groupTiles) ->
                item(key = "h|$sport", contentType = "section_header") {
                    SectionHeader(sport, count = groupTiles.size, bottom = 2.dp, unit = "NETWORK")
                }
                groupTiles.chunked(columns).forEach { row ->
                    item(key = "r|" + row.first().network.id, contentType = "network_row") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { t ->
                                val lead = t.lead
                                val info: Pair<String, Boolean> =
                                    if (lead != null) tileLine(guide[lead.key], now, use24h)
                                    else Pair("Not assigned", false)
                                NetworkCard(
                                    name = t.network.name, mark = t.network.mark,
                                    logo = lead?.logo, others = t.others.size, line = info.first, live = info.second,
                                    found = lead != null,
                                    playing = videoOn && playingTile === t,
                                    modifier = Modifier.weight(1f),
                                    onFocus = { focusedTile = t },
                                    onClick = { playTile(t) },
                                    onLongClick = { if (t.lead == null) pickFor = t.network else menuFor = t }
                                )
                            }
                            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            if (missingTiles.isNotEmpty()) {
                item(key = "missing_picker", contentType = "missing_row") {
                    Spacer(Modifier.height(6.dp))
                    NetworkCard(
                        name = "Assign missing networks (${missingTiles.size})",
                        mark = "+",
                        logo = null,
                        others = 0,
                        line = missingTiles.take(4).joinToString(" · ") { it.network.name },
                        live = false,
                        found = false,
                        playing = false,
                        modifier = Modifier.fillMaxWidth(),
                        onFocus = { focusedTile = null },
                        onClick = { chooseFrom = missingTiles.map { it.network } },
                        onLongClick = { chooseFrom = missingTiles.map { it.network } }
                    )
                }
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(start = SPORTS_MARGIN, end = SPORTS_MARGIN, top = SPORTS_TOP, bottom = 14.dp)
    ) {
        header()
        Spacer(Modifier.height(SportsSpace.RowGap))
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Column(Modifier.weight(1.65f).fillMaxHeight()) {
                list(Modifier.weight(1f))
            }
            Column(Modifier.weight(1f).fillMaxHeight().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Only show live video preview when a network from THIS page is actively playing.
                if (videoOn && playingTile != null) {
                    videoSlot(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp)))
                }
                inspected?.let { t ->
                    val lead = t.lead
                    val prog = lead?.key?.let { guide[it] }
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(colors.surfaceContainerLow)
                    ) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (lead?.logo != null) {
                                    ChannelLogo(lead.logo, 36.dp)
                                } else {
                                    Box(
                                        Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(colors.surfaceContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(t.network.mark, style = type.monoTag.copy(fontWeight = FontWeight.Bold), color = colors.onSurface)
                                    }
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(t.network.name, style = type.body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold), color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        lead?.name ?: "No channel matched",
                                        style = type.caption.copy(fontSize = 11.sp), color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            prog?.first?.let { cur ->
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Box(Modifier.size(6.dp).clip(CircleShape).background(colors.error))
                                        Text("ON NOW", style = type.monoTag.copy(fontSize = 9.sp), color = colors.onSurfaceMuted)
                                    }
                                    Text(cur.title, style = type.body.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium), color = colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            prog?.second?.let { nxt ->
                                Text(
                                    "Next · ${clock(nxt.startMs, use24h)} · ${nxt.title}",
                                    style = type.caption.copy(fontSize = 11.sp), color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (lead != null) {
                            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.outline))
                            Row(
                                Modifier.fillMaxWidth().padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SportsAction(if (playingTile === t) "Full screen" else "Watch", onClick = { playTile(t) })
                                SportsAction(
                                    if (t.others.isNotEmpty()) "Copies (${t.others.size + 1})" else "Change",
                                    onClick = { menuFor = t }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Monochrome Graphite NetworkCard: R20, pure white borderless focus fill. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NetworkCard(
    name: String,
    mark: String,
    logo: String?,
    others: Int,
    line: String,
    live: Boolean,
    found: Boolean,
    playing: Boolean,
    modifier: Modifier,
    onFocus: () -> Unit = {},
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val colors = FranklinTheme.colors
    val type = FranklinTheme.typography
    val ink = if (focused) colors.onPrimary else colors.onSurface
    val dim = if (focused) colors.onPrimary.copy(alpha = 0.72f) else colors.onSurfaceVariant
    Row(
        modifier
            .height(74.dp)
            .sportsFrame(focused, playing, radius = 16.dp, whiteFocus = true)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            }
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (focused) Color(0x14191A1E) else colors.surfaceContainer),
            contentAlignment = Alignment.Center
        ) {
            if (found && logo != null) {
                ChannelLogo(logo, 32.dp)
            } else {
                Text(mark, style = type.monoTag.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold), color = ink, maxLines = 1)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    name,
                    style = type.body.copy(fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold),
                    color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (others > 0) {
                    Text("+$others", style = type.monoTag.copy(fontSize = 10.sp), color = dim, maxLines = 1)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                if (live) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(colors.error))
                }
                Text(line, style = type.caption.copy(fontSize = 11.sp), color = dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Hold OK on a network: watch it, its other copies, a channel of your own, or back to automatic. */
@Composable
private fun NetworkMenu(
    tile: NetworkTile,
    viewModel: SportsViewModel,
    onWatchFull: (LiveChannel) -> Unit,
    onDismiss: () -> Unit
) {
    val net = tile.network
    val lead = tile.lead ?: return
    var mode by remember { mutableStateOf("menu") }
    val first = remember { FocusRequester() }
    when (mode) {
        "copies" -> {
            SportsDialog(onDismiss = { mode = "menu" }, width = 560.dp) {
                LiveText("Other copies of ${net.name}", size = 18.sp, weight = FontWeight.Bold, maxLines = 2)
                LiveText("OK uses that copy.", color = SportsLook.Dim, size = 12.sp)
                Spacer(Modifier.height(8.dp))
                val list = listOf(lead) + tile.others
                LazyColumn(Modifier.heightIn(max = 330.dp).keepFocusWhileHeld(horizontal = false), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    itemsIndexed(list, key = { _, ch -> ch.key }) { i, ch ->
                        ChannelLine(
                            channel = ch,
                            detail = (if (i == 0) "In use" else listOf(ch.sourceName, ch.group).filter { it.isNotBlank() }.joinToString(" · ")),
                            modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
                            onClick = {
                                viewModel.repo.pickLeagueNetwork(net.id, ch.key)
                                LiveTvNotice.show("Saved: ${net.name} uses ${ch.name}")
                                onDismiss()
                            }
                        )
                    }
                }
            }
            LaunchedEffect(Unit) { delay(80); runCatching { first.requestFocus() } }
        }
        "pick" -> ChannelPickerDialog(
            title = "Pick the channel for ${net.name}",
            initial = net.name,
            viewModel = viewModel,
            onPick = { ch ->
                viewModel.repo.pickLeagueNetwork(net.id, ch.key)
                LiveTvNotice.show("Saved: ${net.name} uses ${ch.name}")
                onDismiss()
            },
            onDismiss = { mode = "menu" }
        )
        else -> {
            SportsDialog(onDismiss = onDismiss, width = 460.dp) {
                LiveText(net.name, size = 18.sp, weight = FontWeight.Bold, maxLines = 1)
                LiveText(listOf(lead.name, lead.group).filter { it.isNotBlank() }.joinToString(" · "), color = SportsLook.Dim, size = 12.sp, maxLines = 1)
                Spacer(Modifier.height(8.dp))
                SportsMenuRow("Watch full screen", Modifier.focusRequester(first)) { onDismiss(); onWatchFull(lead) }
                if (tile.others.isNotEmpty()) SportsMenuRow("Other copies…", detail = "${tile.others.size}") { mode = "copies" }
                SportsMenuRow("Pick a different channel…") { mode = "pick" }
                if (tile.picked) SportsMenuRow("Reset to automatic") {
                    viewModel.repo.resetLeagueNetwork(net.id)
                    LiveTvNotice.show("${net.name} is automatic again")
                    onDismiss()
                }
            }
            LaunchedEffect(Unit) { delay(80); runCatching { first.requestFocus() } }
        }
    }
}
