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
    val source: String? = null
)

/** The counts in the status row. */
internal data class AssistantStatus(val addonCount: Int, val channelCount: Int)

/**
 * Reads each source for [AssistantSearchProvider]. Live TV, Calendar and Continue Watching only
 * read what is already on the TV (memory, the stored guide, the cache files); add-on search is
 * the one that goes to the network.
 */
internal class AssistantSearchSources(
    private val context: Context,
    private val entry: AssistantEntryPoint
) {
    /** Normalised channel names, kept while the channel list stays the same object. */
    @Volatile private var nameIndex: Pair<List<LiveChannel>, Map<String, String>>? = null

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

    /** Channels the guide would show: hidden channels, groups and playlists left out, and locked groups. */
    private suspend fun visibleChannels(settings: LiveTvSettings): List<LiveChannel> {
        val channels = displayChannels(settings)
        if (channels.isEmpty()) return emptyList()
        val user = entry.liveTvPreferences().userState.first()
        return liveTvChannelVisibility(channels, user, settings).visible.distinctBy { it.key }
    }

    private fun normalizedNames(channels: List<LiveChannel>): Map<String, String> {
        nameIndex?.let { (list, names) -> if (list === channels) return names }
        val names = HashMap<String, String>(channels.size * 2)
        channels.forEach { names[it.key] = it.name.normalizeForMatching() }
        nameIndex = channels to names
        return names
    }

    /**
     * Channels matching [query] (name, number or the show on now), in [group], and with
     * [nowOnly] only those with a show on now. Exact name (or number) matches first, then by
     * number. Rows are added to [sink] as they are worked out, so a caller that stops waiting
     * still has the first ones.
     */
    suspend fun live(
        query: String?,
        group: String?,
        nowOnly: Boolean,
        limit: Int,
        sink: MutableList<AssistantRow>
    ) {
        val job = currentCoroutineContext()[Job]
        val checkpoint: () -> Unit = { job?.ensureActive() }
        val settings = entry.liveTvPreferences().settings.first()
        val all = visibleChannels(settings)
        if (all.isEmpty()) return
        val shift = settings.epgOffsetMinutes * 60_000L
        val guideNow = System.currentTimeMillis() - shift
        val names = normalizedNames(all)
        val wantedGroup = group?.normalizeForMatching()?.takeIf { it.isNotEmpty() }
        val pool = if (wantedGroup == null) all else all.filter { it.group.normalizeForMatching().contains(wantedGroup) }
        if (pool.isEmpty()) return

        // What's on now: the listings Live TV keeps in memory first, the stored guide for the rest.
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

        val ordered: List<LiveChannel> = if (query.isNullOrBlank()) {
            pool.sortedBy { it.number }
        } else {
            val q = query.trim()
            val nq = q.normalizeForMatching()
            val number = q.takeIf { s -> s.all { it.isDigit() } }?.toIntOrNull()
            fun nameOf(ch: LiveChannel) = names[ch.key] ?: ch.name.normalizeForMatching()
            fun exact(ch: LiveChannel) = (nq.isNotEmpty() && nameOf(ch) == nq) || (number != null && ch.number == number)
            val matched = LinkedHashSet<String>()
            pool.forEach { ch ->
                if (exact(ch) || (nq.isNotEmpty() && nameOf(ch).contains(nq))) matched += ch.key
            }
            // The show on now: from memory (accents ignored), then the stored guide for channels
            // memory has nothing current for (letter case ignored).
            if (nq.isNotEmpty()) {
                val askGuide = ArrayList<String>()
                pool.forEach { ch ->
                    if (ch.key in matched) return@forEach
                    val p = fromMemory(ch)
                    if (p == null) askGuide += ch.key
                    else if (p.title.normalizeForMatching().contains(nq)) {
                        matched += ch.key
                        nowOn[ch.key] = p
                    }
                }
                if (askGuide.isNotEmpty()) {
                    checkpoint()
                    val hits = runCatching {
                        entry.epgDatabase().titleMatches(guideNow, guideNow + 1, q, askGuide, checkpoint)
                    }.getOrDefault(emptyMap())
                    hits.forEach { (key, p) ->
                        if (p.isLive(guideNow)) {
                            matched += key
                            nowOn[key] = p
                        }
                    }
                }
            }
            pool.filter { it.key in matched }
                .sortedWith(compareBy<LiveChannel>({ if (exact(it)) 0 else 1 }, { it.number }))
        }

        var added = 0
        for (chunk in ordered.chunked(LIVE_CHUNK)) {
            fillNow(chunk)
            for (ch in chunk) {
                val p = nowOn[ch.key]
                if (nowOnly && p == null) continue
                sink += liveRow(ch, p, shift)
                if (++added >= limit) return
            }
        }
    }

    private fun liveRow(ch: LiveChannel, program: EpgProgram?, shift: Long): AssistantRow {
        val link = LIVE_CHANNEL_LINK + Uri.encode(ch.key)
        val shown = program?.let { if (shift == 0L) it else it.copy(startMs = it.startMs + shift, stopMs = it.stopMs + shift) }
        val logo = httpUrl(ch.logo) ?: httpUrl(ch.logoBackup)
        return AssistantRow(
            title = ch.name,
            subtitle = shown?.let { "Now: ${it.title}" } ?: ch.group.takeIf { it.isNotBlank() },
            image = logo,
            data = link,
            contentType = AssistantSearchContract.CONTENT_TYPE_LIVE,
            isLive = true,
            year = null,
            durationMs = null,
            kind = AssistantSearchContract.KIND_LIVE,
            intentUri = viewIntent(link),
            backdrop = httpUrl(shown?.icon),
            logo = logo,
            channelNumber = ch.number,
            group = ch.group.takeIf { it.isNotBlank() },
            nowTitle = shown?.title,
            nowEndMs = shown?.stopMs,
            source = ch.sourceName.takeIf { it.isNotBlank() }
        )
    }

    /** How many channels the guide shows (only when this process has the list loaded). */
    suspend fun visibleChannelCount(): Int {
        val channels = entry.channelStore().displayChannels.value
        if (channels.isEmpty()) return 0
        val prefs = entry.liveTvPreferences()
        return liveTvChannelVisibility(channels, prefs.userState.first(), prefs.settings.first()).visible.size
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

    /** Add-on search results, one row per title (the first add-on that returned it). */
    suspend fun catalog(query: String, type: String?, homeCatalogsOnly: Boolean, limit: Int, timeoutMs: Long): List<AssistantRow> {
        val hits = entry.addonSearchEngine().search(query, type, homeCatalogsOnly, timeoutMs)
        val seen = HashSet<String>()
        return hits.asSequence()
            .filter { seen.add("${it.item.apiType}:${it.item.id}") }
            .filter { it.item.id.isNotBlank() && it.item.name.isNotBlank() }
            .take(limit)
            .map(::catalogRow)
            .toList()
    }

    suspend fun addonCount(): Int = entry.addonSearchEngine().searchAddons().size

    private fun catalogRow(hit: AddonSearchHit): AssistantRow {
        val item = hit.item
        val type = item.apiType
        val series = isSeriesLikeType(type)
        val year = yearOf(item.releaseInfo) ?: yearOf(item.released)
        val durationMs = runtimeMs(item.runtime)
        val subtitle = if (series) {
            listOfNotNull(item.releaseInfo?.trim()?.takeIf { it.isNotEmpty() } ?: year?.toString())
        } else {
            listOfNotNull(year?.toString(), durationMs?.let { formatMinutes(it / 60_000) })
        }.joinToString(" · ").ifBlank { null }
        val link = detailLink(type, item.id, hit.addonBaseUrl)
        return AssistantRow(
            title = item.name,
            subtitle = subtitle,
            image = httpUrl(item.poster) ?: httpUrl(item.landscapePoster) ?: httpUrl(item.background),
            data = link,
            contentType = if (series) AssistantSearchContract.CONTENT_TYPE_SERIES else AssistantSearchContract.CONTENT_TYPE_MOVIE,
            isLive = false,
            year = year,
            durationMs = durationMs,
            kind = if (series) AssistantSearchContract.KIND_SERIES else AssistantSearchContract.KIND_MOVIE,
            intentUri = viewIntent(link),
            backdrop = httpUrl(item.background) ?: httpUrl(item.landscapePoster),
            logo = httpUrl(item.logo),
            source = hit.addonName.takeIf { it.isNotBlank() }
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
