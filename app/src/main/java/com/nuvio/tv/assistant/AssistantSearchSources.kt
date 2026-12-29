package com.nuvio.tv.assistant

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.nuvio.tv.MainActivity
import com.nuvio.tv.core.search.AddonSearchHit
import com.nuvio.tv.core.util.normalizeForMatching
import com.nuvio.tv.data.local.AssistantSettings
import com.nuvio.tv.data.local.CachedInProgressItem
import com.nuvio.tv.data.local.CachedNextUpItem
import com.nuvio.tv.domain.model.isSeriesLikeType
import com.nuvio.tv.livetv.calendar.CalendarEntry
import com.nuvio.tv.livetv.calendar.CalendarKind
import com.nuvio.tv.livetv.model.ChannelPlacement
import com.nuvio.tv.livetv.model.EpgProgram
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.ui.liveTvChannelVisibility
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** One result row, in [AssistantSearchContract.COLUMNS] terms (the `_id` is given when the cursor is built). */
internal data class AssistantRow(
    val title: String,
    val subtitle: String?,
    val image: String?,
    val data: String,
    val contentType: String,
    val isLive: Boolean,
    val year: Int?,
    val durationMs: Long?,
    val kind: String,
    val intentUri: String,
    val backdrop: String? = null,
    val logo: String? = null,
    val channelNumber: Int? = null,
    val group: String? = null,
    val nowTitle: String? = null,
    val nowEndMs: Long? = null,
    val progress: Int? = null,
    val airMs: Long? = null,
    val source: String? = null,
    val rating: String? = null,
    val genres: String? = null,
    val overview: String? = null,
    val nowStartMs: Long? = null,
    val mediaType: String? = null
)

/** The counts in the status row. */
internal data class AssistantStatus(val addonCount: Int, val channelCount: Int)

/** Pre-indexed visible Live TV channels so 50k+ playlists search in <15 ms without GC storms. */
private class IndexedChannel(
    val channel: LiveChannel,
    val normName: String,
    val cleanName: String,
    val normGroup: String
)

private class ChannelSearchIndex(
    val sourceChannelsRef: List<LiveChannel>,
    val userState: Any?,
    val settings: LiveTvSettings,
    val entries: List<IndexedChannel>,
    val byKey: Map<String, IndexedChannel>
)

/**
 * Reads each source for [AssistantSearchProvider]. Live TV, Calendar and Continue Watching only
 * read what is already on the TV (memory, the stored guide, the cache files); add-on search is
 * the one that goes to the network.
 */
internal class AssistantSearchSources(
    private val context: Context,
    private val entry: AssistantEntryPoint
) {
    /** Cached visible + pre-normalized channel index; rebuilt only when playlist/user state changes. */
    @Volatile private var channelIndex: ChannelSearchIndex? = null

    suspend fun settings(): AssistantSettings = entry.assistantSettings().current()

    // ------------------------------------------------------------------ Live TV

    /**
     * The channel list as Live TV shows it (your names and numbers). When this process hasn't
     * read it yet, it is read from storage the way the app does at start (only when Live TV is
     * set up), and this waits for it.
     */
    private suspend fun displayChannels(settings: LiveTvSettings): List<LiveChannel> {
        val store = entry.channelStore()
        store.displayChannels.value.takeIf { it.isNotEmpty() }?.let { return it }
        val playlists = entry.liveTvPreferences().playlists.first()
        if (playlists.none { it.liveEnabled }) return emptyList()
        val repo = entry.liveTvRepository()
        if (repo.channels.value.isEmpty()) {
            if (!settings.showInSidebar) return emptyList()
            repo.ensureLoaded(updateCheckDelayMs = 20_000)
        }
        return store.displayChannels.first { it.isNotEmpty() }
    }

    /** Cached visible + pre-normalized channel index keyed by displayChannels identity + userState + settings. */
    private suspend fun channelIndex(settings: LiveTvSettings): ChannelSearchIndex? {
        val channels = displayChannels(settings)
        if (channels.isEmpty()) return null
        val user = entry.liveTvPreferences().userState.first()
        channelIndex?.let { cached ->
            if (cached.sourceChannelsRef === channels && cached.userState == user && cached.settings == settings) {
                return cached
            }
        }
        val visible = liveTvChannelVisibility(channels, user, settings).visible
        val seen = HashSet<String>(visible.size * 2)
        val entries = ArrayList<IndexedChannel>(visible.size)
        val byKey = HashMap<String, IndexedChannel>(visible.size * 2)
        for (ch in visible) {
            if (!seen.add(ch.key)) continue
            val normName = ch.name.normalizeForMatching()
            val cleanName = cleanChannelName(ch.name).normalizeForMatching().ifEmpty { normName }
            val normGroup = ch.group.normalizeForMatching()
            val entryItem = IndexedChannel(ch, normName, cleanName, normGroup)
            entries += entryItem
            byKey[ch.key] = entryItem
        }
        return ChannelSearchIndex(channels, user, settings, entries, byKey).also { channelIndex = it }
    }

    /**
     * Channels matching [query] (clean name, number, or EPG show in [fromMs]..[toMs]), in [group],
     * and with [nowOnly] only those with a show airing now. Uses the cached channel index (<15 ms)
     * plus direct SQLite `listings JOIN chan` (<30 ms) so 50k+ channel playlists never time out.
     */
    suspend fun live(
        query: String?,
        group: String?,
        nowOnly: Boolean,
        fromMs: Long?,
        toMs: Long?,
        limit: Int,
        sink: MutableList<AssistantRow>
    ) {
        val job = currentCoroutineContext()[Job]
        val checkpoint: () -> Unit = { job?.ensureActive() }
        val settings = entry.liveTvPreferences().settings.first()
        val idx = channelIndex(settings) ?: return
        val shift = settings.epgOffsetMinutes * 60_000L
        val guideNow = System.currentTimeMillis() - shift
        val epgFrom = (fromMs?.let { it - shift } ?: guideNow)
        val epgTo = (toMs?.let { it - shift } ?: (guideNow + 1L)).coerceAtLeast(epgFrom + 1L)
        val wantedGroup = group?.normalizeForMatching()?.takeIf { it.isNotEmpty() }

        val memory = entry.liveTvRepository().programs.value
        fun fromMemory(ch: LiveChannel): EpgProgram? =
            (memory[ch.key] ?: memory[ChannelPlacement.baseKeyOf(ch.key)])?.firstOrNull { it.isLive(guideNow) }

        val nowOn = HashMap<String, EpgProgram?>()
        fun fillNow(chunk: List<LiveChannel>) {
            val missing = chunk.filter { ch ->
                if (ch.key in nowOn) return@filter false
                val p = fromMemory(ch)
                if (p != null) nowOn[ch.key] = p
                p == null
            }
            if (missing.isEmpty()) return
            checkpoint()
            val listings = runCatching {
                entry.epgDatabase().range(guideNow, guideNow + 1, light = true, channels = missing.map { it.key }, checkpoint = checkpoint)
            }.getOrDefault(emptyMap())
            missing.forEach { ch -> nowOn[ch.key] = listings[ch.key]?.firstOrNull { it.isLive(guideNow) } }
        }

        // Fast path: "What's on now?" (no query, no group, nowOnly=true) — query SQLite listings JOIN chan directly!
        if (query.isNullOrBlank() && wantedGroup == null && nowOnly) {
            val picked = ArrayList<Pair<LiveChannel, EpgProgram>>(limit)
            val seenKeys = HashSet<String>(limit * 2)
            for (item in idx.entries) {
                val p = fromMemory(item.channel) ?: continue
                if (seenKeys.add(item.channel.key)) {
                    picked += item.channel to p
                    if (picked.size >= limit) break
                }
            }
            if (picked.size < limit) {
                checkpoint()
                val dbNow = runCatching {
                    entry.epgDatabase().liveNowSample(guideNow, limit = limit * 2, checkpoint = checkpoint)
                }.getOrDefault(emptyList())
                for ((key, prog) in dbNow) {
                    val item = idx.byKey[key] ?: continue
                    if (seenKeys.add(item.channel.key)) {
                        picked += item.channel to prog
                        if (picked.size >= limit) break
                    }
                }
            }
            picked.sortBy { it.first.number }
            for ((ch, prog) in picked) {
                sink += liveRow(ch, prog, shift, guideNow)
            }
            return
        }

        val pool = if (wantedGroup == null) {
            idx.entries
        } else {
            idx.entries.filter { it.normGroup.contains(wantedGroup) }
        }
        if (pool.isEmpty()) return

        if (query.isNullOrBlank()) {
            val ordered = pool.map { it.channel }.sortedBy { it.number }
            var added = 0
            for (chunk in ordered.chunked(LIVE_CHUNK)) {
                fillNow(chunk)
                for (ch in chunk) {
                    val p = nowOn[ch.key]
                    if (nowOnly && p == null) continue
                    sink += liveRow(ch, p, shift, guideNow)
                    if (++added >= limit) return
                }
            }
            return
        }

        val q = query.trim()
        val nq = q.normalizeForMatching()
        val tokens = nq.split(' ').filter { it.isNotEmpty() }
        val number = q.takeIf { s -> s.all { it.isDigit() } }?.toIntOrNull()

        // Score every matching channel in a single linear pass over pre-normalized strings (<15 ms for 57k channels).
        val scored = ArrayList<Pair<Int, LiveChannel>>()
        val matchedKeys = HashSet<String>()
        for (item in pool) {
            val ch = item.channel
            val rank = when {
                number != null && ch.number == number -> 0
                nq.isNotEmpty() && (item.cleanName == nq || item.normName == nq) -> 1
                nq.isNotEmpty() && (item.cleanName.startsWith(nq) || item.normName.startsWith(nq)) -> 2
                tokens.size > 1 && tokens.all { tok -> item.cleanName.contains(tok) } -> 3
                nq.isNotEmpty() && (item.cleanName.contains(nq) || item.normName.contains(nq)) -> 4
                else -> -1
            }
            if (rank >= 0) {
                matchedKeys += ch.key
                scored += rank to ch
            }
        }

        // Direct EPG title search (in-memory live first, then 1 direct SQLite JOIN across epgFrom..epgTo).
        if (nq.isNotEmpty()) {
            val allowedPoolKeys = if (wantedGroup == null) null else pool.mapTo(HashSet(pool.size * 2)) { it.channel.key }
            for (item in pool) {
                if (item.channel.key in matchedKeys) continue
                val p = fromMemory(item.channel) ?: continue
                if (p.title.normalizeForMatching().contains(nq)) {
                    matchedKeys += item.channel.key
                    nowOn[item.channel.key] = p
                    scored += 5 to item.channel
                }
            }
            checkpoint()
            val dbHits = runCatching {
                entry.epgDatabase().searchListingsByTitle(epgFrom, epgTo, q, limit = (limit * 2).coerceAtLeast(32), checkpoint = checkpoint)
            }.getOrDefault(emptyList())
            for ((key, prog) in dbHits) {
                if (allowedPoolKeys != null && key !in allowedPoolKeys) continue
                val item = idx.byKey[key] ?: continue
                if (nowOnly && !prog.isLive(guideNow)) continue
                if (key !in nowOn) nowOn[key] = prog
                if (matchedKeys.add(key)) {
                    scored += (if (prog.isLive(guideNow)) 5 else 6) to item.channel
                }
            }
        }

        if (scored.isEmpty()) return
        scored.sortWith(compareBy<Pair<Int, LiveChannel>>({ it.first }, { it.second.number }))
        val ordered = scored.take((limit * 3).coerceAtLeast(36)).map { it.second }

        var added = 0
        for (chunk in ordered.chunked(LIVE_CHUNK)) {
            fillNow(chunk)
            for (ch in chunk) {
                val p = nowOn[ch.key]
                if (nowOnly && (p == null || !p.isLive(guideNow))) continue
                sink += liveRow(ch, p, shift, guideNow)
                if (++added >= limit) return
            }
        }
    }

    private fun liveRow(ch: LiveChannel, program: EpgProgram?, shift: Long, guideNow: Long): AssistantRow {
        val link = LIVE_CHANNEL_LINK + Uri.encode(ch.key)
        val shown = program?.let { if (shift == 0L) it else it.copy(startMs = it.startMs + shift, stopMs = it.stopMs + shift) }
        val isAiringNow = program?.isLive(guideNow) == true
        val progressPct = if (isAiringNow && program != null && program.stopMs > program.startMs) {
            (((guideNow - program.startMs).toDouble() / (program.stopMs - program.startMs)) * 100.0)
                .roundToInt().coerceIn(0, 100)
        } else null
        val logo = httpUrl(ch.logo) ?: httpUrl(ch.logoBackup)
        val subtitle = when {
            shown != null && isAiringNow -> "Now: ${shown.title}"
            shown != null -> shown.title
            else -> ch.group.takeIf { it.isNotBlank() }
        }
        return AssistantRow(
            title = ch.name,
            subtitle = subtitle,
            image = logo,
            data = link,
            contentType = AssistantSearchContract.CONTENT_TYPE_LIVE,
            isLive = true,
            year = null,
            durationMs = shown?.let { (it.stopMs - it.startMs).takeIf { d -> d > 0 } },
            kind = AssistantSearchContract.KIND_LIVE,
            intentUri = viewIntent(link),
            backdrop = httpUrl(shown?.icon),
            logo = logo,
            channelNumber = ch.number,
            group = ch.group.takeIf { it.isNotBlank() },
            nowTitle = shown?.title,
            nowEndMs = shown?.stopMs,
            progress = progressPct,
            airMs = if (!isAiringNow) shown?.startMs else null,
            source = ch.sourceName.takeIf { it.isNotBlank() },
            nowStartMs = shown?.startMs,
            mediaType = "Live"
        )
    }

    /** How many channels the guide shows (only when this process has the list loaded). */
    suspend fun visibleChannelCount(): Int {
        val channels = entry.channelStore().displayChannels.value
        if (channels.isEmpty()) return 0
        val prefs = entry.liveTvPreferences()
        return channelIndex(prefs.settings.first())?.entries?.size ?: 0
    }

    // ------------------------------------------------------------------ Continue Watching

    /** In progress first, then next up; most recent first in each. */
    suspend fun continueWatching(query: String?, limit: Int): List<AssistantRow> {
        // The cache files are per profile: let the active profile load first.
        withTimeoutOrNull(PROFILE_WAIT_MS) { entry.profileManager().activeProfileReady.first { it } }
        val cache = entry.continueWatchingCache()
        val nq = query?.normalizeForMatching()?.takeIf { it.isNotEmpty() }
        fun matches(vararg texts: String?) = nq == null || texts.any { it != null && it.normalizeForMatching().contains(nq) }
        val seen = HashSet<String>()
        val rows = ArrayList<AssistantRow>()
        cache.getInProgressSnapshot()
            .sortedByDescending { it.lastWatched }
            .filter { matches(it.name, it.episodeTitle) }
            .forEach { if (seen.add(it.contentId) && rows.size < limit) rows += inProgressRow(it) }
        if (rows.size < limit) {
            cache.getNextUpSnapshot()
                .sortedByDescending { it.sortTimestamp }
                .filter { matches(it.name, it.episodeTitle) }
                .forEach { if (seen.add(it.contentId) && rows.size < limit) rows += nextUpRow(it) }
        }
        return rows
    }

    private fun inProgressRow(item: CachedInProgressItem): AssistantRow {
        val code = episodeCode(item.season, item.episode)
        val left = if (item.duration > 0 && item.position in 0 until item.duration) {
            formatMinutes((item.duration - item.position + 59_999) / 60_000) + " left"
        } else null
        val progress = item.progressPercent?.coerceIn(0f, 100f)?.roundToInt()
            ?: if (item.duration > 0) ((item.position.toDouble() / item.duration) * 100).roundToInt().coerceIn(0, 100) else null
        return AssistantRow(
            title = item.name,
            subtitle = listOfNotNull(code, left ?: progress?.let { "$it% watched" }).joinToString(" · ").ifBlank { null },
            image = httpUrl(item.poster) ?: httpUrl(item.backdrop),
            data = detailLink(item.contentType, item.contentId, null),
            contentType = if (code != null) AssistantSearchContract.CONTENT_TYPE_EPISODE else AssistantSearchContract.CONTENT_TYPE_MOVIE,
            isLive = false,
            year = yearOf(item.releaseInfo),
            durationMs = item.duration.takeIf { it > 0 },
            kind = AssistantSearchContract.KIND_CONTINUE,
            intentUri = resumeIntent(
                contentId = item.contentId, contentType = item.contentType, videoId = item.videoId, name = item.name,
                poster = item.poster, backdrop = item.backdrop, logo = item.logo,
                season = item.season, episode = item.episode, episodeTitle = item.episodeTitle
            ),
            backdrop = httpUrl(item.backdrop),
            logo = httpUrl(item.logo),
            progress = progress ?: 0
        )
    }

    private fun nextUpRow(item: CachedNextUpItem): AssistantRow {
        val code = episodeCode(item.season, item.episode)
        val detail = detailLink(item.contentType, item.contentId, null)
        val status = if (item.hasAired) "Up next" else item.airDateLabel?.takeIf { it.isNotBlank() } ?: "Coming soon"
        return AssistantRow(
            title = item.name,
            subtitle = listOfNotNull(code, status).joinToString(" · "),
            image = httpUrl(item.poster) ?: httpUrl(item.backdrop),
            data = detail,
            contentType = AssistantSearchContract.CONTENT_TYPE_EPISODE,
            isLive = false,
            year = yearOf(item.releaseInfo),
            durationMs = null,
            kind = AssistantSearchContract.KIND_CONTINUE,
            // An episode that hasn't aired can't be played yet: its page instead.
            intentUri = if (item.hasAired) {
                resumeIntent(
                    contentId = item.contentId, contentType = item.contentType, videoId = item.videoId, name = item.name,
                    poster = item.poster, backdrop = item.backdrop, logo = item.logo,
                    season = item.season, episode = item.episode, episodeTitle = item.episodeTitle
                )
            } else {
                viewIntent(detail)
            },
            backdrop = httpUrl(item.backdrop),
            logo = httpUrl(item.logo),
            progress = 0
        )
    }

    // ------------------------------------------------------------------ Calendar

    /** Calendar entries airing in [fromMs, toMs], soonest first. Only what the Calendar already has. */
    suspend fun calendar(fromMs: Long, toMs: Long, query: String?, limit: Int): List<AssistantRow> {
        val repo = entry.liveCalendarRepository()
        // As the Calendar screen does; does nothing when it's already running.
        repo.start()
        val entries = repo.state.value.entries
        if (entries.isEmpty()) return emptyList()
        val use24h = entry.liveTvPreferences().settings.first().use24HourClock
        val zone = ZoneId.systemDefault()
        val nq = query?.normalizeForMatching()?.takeIf { it.isNotEmpty() }
        fun whenMs(e: CalendarEntry) = e.airMs ?: e.day.atStartOfDay(zone).toInstant().toEpochMilli()
        fun matches(e: CalendarEntry): Boolean {
            if (nq == null) return true
            val texts = listOfNotNull(
                e.title, e.episodeTitle?.takeIf { !e.spoiler }, e.network, e.league
            ) + e.teams.flatMap { listOfNotNull(it.name, it.abbr) }
            return texts.any { it.normalizeForMatching().contains(nq) }
        }
        val seen = HashSet<String>()
        return entries.asSequence()
            .filter { whenMs(it) in fromMs..toMs && matches(it) }
            .sortedBy { whenMs(it) }
            // A game over several days is listed once a day: once is enough here.
            .filter { seen.add(if (it.kind == CalendarKind.GAME) "game|${it.eventId ?: it.key}" else it.key) }
            .mapNotNull { calendarRow(it, use24h, zone) }
            .take(limit)
            .toList()
    }

    private fun calendarRow(e: CalendarEntry, use24h: Boolean, zone: ZoneId): AssistantRow? {
        val whenLabel = whenLabel(e.airMs, e.day, use24h, zone)
        return when (e.kind) {
            CalendarKind.GAME -> {
                val link = e.eventId?.takeIf { it.isNotBlank() }?.let { LIVE_GAME_LINK + Uri.encode(it) }
                    ?: e.guide?.let { LIVE_CHANNEL_LINK + Uri.encode(it.channelKey) }
                    ?: return null
                AssistantRow(
                    title = e.title,
                    subtitle = listOfNotNull(e.league, if (e.live) e.score ?: "Live" else whenLabel).joinToString(" · ").ifBlank { null },
                    image = httpUrl(e.poster) ?: e.teams.firstNotNullOfOrNull { httpUrl(it.logo) },
                    data = link,
                    contentType = AssistantSearchContract.CONTENT_TYPE_LIVE,
                    isLive = e.live,
                    year = null,
                    durationMs = e.runtimeMin?.takeIf { it > 0 }?.let { it * 60_000L },
                    kind = AssistantSearchContract.KIND_CALENDAR,
                    intentUri = viewIntent(link),
                    backdrop = httpUrl(e.background),
                    airMs = e.airMs,
                    source = e.guide?.playlist
                )
            }
            CalendarKind.EPISODE, CalendarKind.MOVIE -> {
                if (e.contentId.isBlank() || e.type.isBlank()) return null
                val link = detailLink(e.type, e.contentId, e.addonBaseUrl)
                val code = episodeCode(e.season, e.episode)
                val subtitle = if (e.kind == CalendarKind.EPISODE) {
                    listOfNotNull(code, whenLabel, e.network?.takeIf { e.airMs == null })
                } else {
                    listOfNotNull(whenLabel, e.network)
                }.joinToString(" · ").ifBlank { null }
                AssistantRow(
                    title = e.title,
                    subtitle = subtitle,
                    image = httpUrl(e.poster) ?: httpUrl(e.background),
                    data = link,
                    contentType = if (e.kind == CalendarKind.EPISODE) {
                        AssistantSearchContract.CONTENT_TYPE_EPISODE
                    } else {
                        AssistantSearchContract.CONTENT_TYPE_MOVIE
                    },
                    isLive = e.live,
                    year = if (e.kind == CalendarKind.MOVIE) e.day.year else null,
                    durationMs = e.runtimeMin?.takeIf { it > 0 }?.let { it * 60_000L },
                    kind = AssistantSearchContract.KIND_CALENDAR,
                    intentUri = viewIntent(link),
                    // Spoilers stay hidden: no episode title or still for an episode you haven't reached.
                    backdrop = httpUrl(e.background) ?: httpUrl(e.episodeImage.takeIf { !e.spoiler }),
                    nowTitle = e.episodeTitle?.takeIf { !e.spoiler && it.isNotBlank() },
                    airMs = e.airMs,
                    source = e.guide?.playlist
                )
            }
        }
    }

    // ------------------------------------------------------------------ Add-on catalogs

    private class MergedCatalogHit(
        var primary: AddonSearchHit,
        val canonicalType: String,
        val normTitle: String,
        var imdbId: String?,
        var year: Int?,
        var durationMs: Long?,
        var poster: String?,
        var backdrop: String?,
        var logo: String?,
        var imdbRating: Float?,
        var genres: List<String>,
        var description: String?,
        var releaseInfo: String?
    ) {
        fun merge(other: AddonSearchHit, otherImdb: String?, otherYear: Int?, otherDuration: Long?) {
            val o = other.item
            // Prefer IMDb-backed (tt...) detail link when merging Cinemeta + TMDB add-ons.
            if (primary.item.id.startsWith("tmdb:", ignoreCase = true) && o.id.startsWith("tt", ignoreCase = true)) {
                primary = other
            }
            if (imdbId == null && otherImdb != null) imdbId = otherImdb
            if (year == null && otherYear != null) year = otherYear
            if (durationMs == null && otherDuration != null) durationMs = otherDuration
            if (poster == null) poster = httpUrl(o.poster) ?: httpUrl(o.landscapePoster)
            if (backdrop == null) backdrop = httpUrl(o.background) ?: httpUrl(o.landscapePoster)
            if (logo == null) logo = httpUrl(o.logo)
            if (imdbRating == null && o.imdbRating != null && o.imdbRating > 0f) imdbRating = o.imdbRating
            if (genres.isEmpty() && o.genres.isNotEmpty()) genres = o.genres
            if (description.isNullOrBlank() && !o.description.isNullOrBlank()) description = o.description
            if (releaseInfo.isNullOrBlank() && !o.releaseInfo.isNullOrBlank()) releaseInfo = o.releaseInfo
        }
    }

    /**
     * Add-on search results: cross-addon deduplicated (IMDb ID + canonical type/title/year),
     * metadata-merged across Cinemeta & TMDB/AIOStreams, collections filtered unless requested,
     * and ranked by relevance + rating.
     */
    suspend fun catalog(query: String, type: String?, homeCatalogsOnly: Boolean, limit: Int, timeoutMs: Long): List<AssistantRow> {
        val hits = entry.addonSearchEngine().search(query, type, homeCatalogsOnly, timeoutMs)
        val nq = query.normalizeForMatching()
        val qTokens = nq.split(' ').filter { it.isNotEmpty() }
        val wantsCollections = nq.contains("collection")

        val merged = ArrayList<MergedCatalogHit>()
        val byImdb = HashMap<String, MergedCatalogHit>()
        val byTitleYear = HashMap<String, MergedCatalogHit>()
        val byTitleOnly = HashMap<String, MergedCatalogHit>()

        for (hit in hits) {
            val item = hit.item
            if (item.id.isBlank() || item.name.isBlank()) continue
            val rawType = item.apiType.lowercase(Locale.ROOT)
            if (!wantsCollections && (rawType == "collections" || rawType == "collection")) continue
            val canonicalType = if (isSeriesLikeType(rawType)) "series" else "movie"
            val normTitle = item.name.normalizeForMatching()
            val imdb = extractImdbId(item.imdbId) ?: extractImdbId(item.id)
            val year = yearOf(item.releaseInfo) ?: yearOf(item.released)
            val durationMs = runtimeMs(item.runtime)

            val imdbKey = imdb?.let { "$canonicalType|$it" }
            val titleYearKey = if (year != null) "$canonicalType|$normTitle|$year" else null
            val titleOnlyKey = "$canonicalType|$normTitle"

            val existing = imdbKey?.let { byImdb[it] }
                ?: titleYearKey?.let { byTitleYear[it] }
                ?: if (year == null) byTitleOnly[titleOnlyKey] else byTitleOnly[titleOnlyKey]?.takeIf { it.year == null }

            if (existing != null) {
                existing.merge(hit, imdb, year, durationMs)
                if (imdbKey != null) byImdb.putIfAbsent(imdbKey, existing)
                val mergedYear = existing.year
                if (mergedYear != null) byTitleYear.putIfAbsent("$canonicalType|$normTitle|$mergedYear", existing)
                continue
            }

            val entryHit = MergedCatalogHit(
                primary = hit,
                canonicalType = canonicalType,
                normTitle = normTitle,
                imdbId = imdb,
                year = year,
                durationMs = durationMs,
                poster = httpUrl(item.poster) ?: httpUrl(item.landscapePoster) ?: httpUrl(item.background),
                backdrop = httpUrl(item.background) ?: httpUrl(item.landscapePoster),
                logo = httpUrl(item.logo),
                imdbRating = item.imdbRating?.takeIf { it > 0f },
                genres = item.genres,
                description = item.description?.trim()?.takeIf { it.isNotEmpty() },
                releaseInfo = item.releaseInfo?.trim()?.takeIf { it.isNotEmpty() }
            )
            merged += entryHit
            if (imdbKey != null) byImdb[imdbKey] = entryHit
            if (titleYearKey != null) byTitleYear[titleYearKey] = entryHit
            byTitleOnly.putIfAbsent(titleOnlyKey, entryHit)
        }

        fun score(m: MergedCatalogHit): Double {
            var s = 0.0
            when {
                m.normTitle == nq -> s += 1000.0
                m.normTitle.startsWith(nq) -> s += 620.0
                qTokens.size > 1 && qTokens.all { m.normTitle.contains(it) } -> s += 420.0
                nq.isNotEmpty() && m.normTitle.contains(nq) -> s += 200.0
            }
            m.imdbRating?.let { s += it * 12.0 }
            if (m.poster != null) s += 40.0
            if (m.description != null) s += 20.0
            if (m.genres.isNotEmpty()) s += 10.0
            if (m.imdbId != null) s += 15.0
            return s
        }

        return merged
            .sortedByDescending(::score)
            .take(limit)
            .map(::mergedCatalogRow)
    }

    suspend fun addonCount(): Int = entry.addonSearchEngine().searchAddons().size

    private fun mergedCatalogRow(m: MergedCatalogHit): AssistantRow {
        val hit = m.primary
        val item = hit.item
        val type = item.apiType
        val series = m.canonicalType == "series"
        val ratingStr = m.imdbRating?.let { String.format(Locale.US, "%.1f", it) }
        val genresStr = m.genres.asSequence().map { it.trim() }.filter { it.isNotEmpty() }.take(3).joinToString(" · ").ifBlank { null }
        val overview = m.description?.replace(WHITESPACE, " ")?.take(220)
        val subtitle = if (series) {
            listOfNotNull(m.releaseInfo ?: m.year?.toString(), ratingStr?.let { "★ $it" }, genresStr?.substringBefore(" · "))
        } else {
            listOfNotNull(m.year?.toString(), m.durationMs?.let { formatMinutes(it / 60_000) }, ratingStr?.let { "★ $it" })
        }.joinToString(" · ").ifBlank { null }
        val link = detailLink(type, item.id, hit.addonBaseUrl)
        return AssistantRow(
            title = item.name,
            subtitle = subtitle,
            image = m.poster ?: m.backdrop,
            data = link,
            contentType = if (series) AssistantSearchContract.CONTENT_TYPE_SERIES else AssistantSearchContract.CONTENT_TYPE_MOVIE,
            isLive = false,
            year = m.year,
            durationMs = m.durationMs,
            kind = if (series) AssistantSearchContract.KIND_SERIES else AssistantSearchContract.KIND_MOVIE,
            intentUri = viewIntent(link),
            backdrop = m.backdrop,
            logo = m.logo,
            source = hit.addonName.takeIf { it.isNotBlank() },
            rating = ratingStr,
            genres = genresStr,
            overview = overview,
            mediaType = if (series) "Series" else "Movie"
        )
    }

    // ------------------------------------------------------------------ links and text

    /** An explicit VIEW intent for MainActivity with [link] as its data. */
    private fun viewIntent(link: String): String =
        Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .setData(Uri.parse(link))
            .toUri(Intent.URI_INTENT_SCHEME)

    /** The resume intent the launcher's Continue Watching channel uses (ProgramBuilder.buildPlayUri). */
    private fun resumeIntent(
        contentId: String,
        contentType: String,
        videoId: String,
        name: String,
        poster: String?,
        backdrop: String?,
        logo: String?,
        season: Int?,
        episode: Int?,
        episodeTitle: String?
    ): String = Intent(context, MainActivity::class.java).apply {
        action = Intent.ACTION_VIEW
        putExtra("contentId", contentId)
        putExtra("contentType", contentType)
        putExtra("videoId", videoId)
        putExtra("name", name)
        putExtra("poster", poster)
        putExtra("backdrop", backdrop)
        putExtra("logo", logo)
        season?.let { putExtra("season", it) }
        episode?.let { putExtra("episode", it) }
        episodeTitle?.let { putExtra("episodeTitle", it) }
        putExtra("launchMode", "stream")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }.toUri(Intent.URI_INTENT_SCHEME)

    private fun whenLabel(airMs: Long?, day: LocalDate, use24h: Boolean, zone: ZoneId): String {
        val today = LocalDate.now(zone)
        val at = airMs?.let { Instant.ofEpochMilli(it).atZone(zone) }
        val date = at?.toLocalDate() ?: day
        val dayLabel = when {
            date == today -> if (at != null && at.hour >= 17) "Tonight" else "Today"
            date == today.plusDays(1) -> "Tomorrow"
            date == today.minusDays(1) -> "Yesterday"
            date.isAfter(today) && date.isBefore(today.plusDays(7)) ->
                date.format(DateTimeFormatter.ofPattern("EEE", Locale.getDefault()))
            else -> date.format(DateTimeFormatter.ofPattern("MMM d", Locale.getDefault()))
        }
        val time = at?.format(DateTimeFormatter.ofPattern(if (use24h) "HH:mm" else "h:mm a", Locale.getDefault()))
        return listOfNotNull(dayLabel, time).joinToString(" ")
    }

    companion object {
        private const val LIVE_CHUNK = 100
        private const val PROFILE_WAIT_MS = 500L
        private const val LIVE_CHANNEL_LINK = "nuvio://livetv/channel/"
        private const val LIVE_GAME_LINK = "nuvio://livetv/game/"
        private val YEAR = Regex("""\b(19|20)\d{2}\b""")
        private val HOURS = Regex("""(\d+)\s*h""")
        private val MINUTES = Regex("""(\d+)\s*m""")
        private val LEADING_NUMBER = Regex("""^(\d+)""")
        private val IMDB_ID = Regex("""\b(tt\d{5,10})\b""", RegexOption.IGNORE_CASE)
        private val WHITESPACE = Regex("""\s+""")
        private val CHANNEL_PREFIX = Regex("""^(?:[A-Z]{2,3}\s*[:|\-/]\s*|\|[A-Z]{2,3}\|\s*|\[[^\]]+\]\s*)+""")
        private val CHANNEL_BRACKETS = Regex("""\[[^\]]*]|\([^)]*\)""")
        private val CHANNEL_TAGS = Regex("""\b(?:UHD|FHD|QHD|HD|SD|4K|8K|HEVC|H\.?265|H\.?264|RAW|VIP|BACKUP|BK|50FPS|60FPS|25FPS|MULTI|AUDIO)\b""", RegexOption.IGNORE_CASE)

        fun cleanChannelName(raw: String): String = raw
            .replace(CHANNEL_PREFIX, "")
            .replace(CHANNEL_BRACKETS, " ")
            .replace(CHANNEL_TAGS, " ")
            .replace(WHITESPACE, " ")
            .trim()

        fun extractImdbId(raw: String?): String? =
            raw?.let { IMDB_ID.find(it)?.groupValues?.get(1)?.lowercase(Locale.ROOT) }

        /** `nuvio://detail/<type>/<id>`, with `?addon=` when the add-on that serves it is known. */
        fun detailLink(type: String, id: String, addonBaseUrl: String?): String = buildString {
            append("nuvio://detail/").append(Uri.encode(type.trim())).append('/').append(Uri.encode(id.trim()))
            addonBaseUrl?.trim()?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }?.let {
                append("?addon=").append(Uri.encode(it))
            }
        }

        fun httpUrl(url: String?): String? =
            url?.trim()?.takeIf { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }

        fun yearOf(text: String?): Int? = text?.let { YEAR.find(it)?.value?.toIntOrNull() }

        fun episodeCode(season: Int?, episode: Int?): String? =
            if (season == null || episode == null) null else String.format(Locale.US, "S%02dE%02d", season, episode)

        /** "2h 44m", "1h", "42 min". */
        fun formatMinutes(minutes: Long): String {
            val h = minutes / 60
            val m = minutes % 60
            return when {
                h == 0L -> "$m min"
                m == 0L -> "${h}h"
                else -> "${h}h ${m}m"
            }
        }

        /** An add-on's runtime ("164 min", "2h 44min", "45") in ms. */
        fun runtimeMs(runtime: String?): Long? {
            val text = runtime?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
            val hours = HOURS.find(text)?.groupValues?.get(1)?.toLongOrNull()
            val minutes = MINUTES.find(text)?.groupValues?.get(1)?.toLongOrNull()
            val total = if (hours != null || minutes != null) {
                (hours ?: 0L) * 60 + (minutes ?: 0L)
            } else {
                LEADING_NUMBER.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: return null
            }
            return total.takeIf { it > 0 }?.let { it * 60_000L }
        }
    }
}
