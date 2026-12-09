package com.nuvio.tv.screensaver

import android.content.Context
import android.text.format.DateFormat
import android.util.Log
import com.nuvio.tv.data.local.ContinueWatchingEnrichmentCache
import com.nuvio.tv.livetv.calendar.CalendarKind
import com.nuvio.tv.livetv.calendar.CalendarReason
import com.nuvio.tv.livetv.calendar.CalendarRepository
import com.nuvio.tv.livetv.sports.GameState
import com.nuvio.tv.livetv.sports.Side
import com.nuvio.tv.livetv.sports.Sport
import com.nuvio.tv.livetv.sports.SportsCatalog
import com.nuvio.tv.livetv.sports.SportsEvent
import com.nuvio.tv.livetv.sports.SportsFollows
import com.nuvio.tv.livetv.sports.SportsRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the screensaver reads from the launcher (all singletons the app already runs). */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface ScreensaverEntryPoint {
    fun screensaverCalendar(): CalendarRepository
    fun screensaverSports(): SportsRepository
    fun screensaverContinueWatching(): ContinueWatchingEnrichmentCache
    fun screensaverHttp(): OkHttpClient
}

/**
 * Builds the screensaver's artwork list and its small context notes from the launcher's own data:
 * the Calendar (followed shows, belled films), Continue watching, the user's teams, and Nuvio's
 * popular catalogue (Cinemeta "top", refreshed at most every [POPULAR_TTL_MS]) as the default.
 */
internal class ScreensaverSources(private val context: Context, private val entry: ScreensaverEntryPoint) {
    private val zone: ZoneId get() = ZoneId.systemDefault()
    private val popularFile = File(context.cacheDir, "screensaver/popular.json")

    fun start() {
        // Both are idempotent and already running whenever the launcher has been opened; they
        // read their disk caches first and keep their own network schedule.
        runCatching { entry.screensaverCalendar().start() }
        runCatching { entry.screensaverSports().start() }
    }

    /** Personal art first (planned, then watching), then the popular default, then the pack. */
    suspend fun pool(allowNetwork: Boolean): List<ArtItem> {
        val out = ArrayList<ArtItem>()
        out += calendarArt()
        out += continueWatchingArt()
        out += popularArt(allowNetwork)
        out += ArtLayerStore.PACK.map {
            ArtItem(it.key, ArtSource.PACK, null, null, it.credit, it.title)
        }
        return out.distinctBy { it.key }
    }

    private fun calendarArt(): List<ArtItem> {
        val now = System.currentTimeMillis()
        val until = now + 7 * DAY_MS
        val wanted = setOf(CalendarReason.BELL, CalendarReason.LIBRARY, CalendarReason.WATCHING)
        return entry.screensaverCalendar().state.value.entries.asSequence()
            .filter { it.kind != CalendarKind.GAME && !it.background.isNullOrBlank() && !it.watched }
            .filter { e -> e.reasons.any { it in wanted } }
            .filter { e -> (e.airMs ?: e.day.atStartOfDay(zone).toInstant().toEpochMilli()) in (now - 6 * HOUR_MS)..until }
            .sortedBy { it.airMs ?: Long.MAX_VALUE }
            .take(3)
            .map { e ->
                val url = hiRes(e.background!!)
                val whenText = e.airMs?.let { whenLabel(it) } ?: dayLabel(e.day)
                ArtItem(
                    key = ArtLayerStore.keyFor(url),
                    source = ArtSource.CALENDAR,
                    imageUrl = url,
                    logoUrl = null,
                    eyebrow = listOfNotNull(whenText, e.episodeCode?.replace(" · ", " ")).joinToString(" · "),
                    title = e.title,
                    meta = e.network,
                )
            }.toList()
    }

    private suspend fun continueWatchingArt(): List<ArtItem> = runCatching {
        val cache = entry.screensaverContinueWatching()
        val inProgress = cache.getInProgressSnapshot().sortedByDescending { it.lastWatched }.take(3).mapNotNull { p ->
            val url = p.backdrop?.takeIf { it.isNotBlank() }?.let(::hiRes) ?: return@mapNotNull null
            ArtItem(
                ArtLayerStore.keyFor(url), ArtSource.CONTINUE_WATCHING, url, p.logo,
                listOfNotNull("Continue watching", episode(p.season, p.episode)).joinToString(" · "),
                p.name, listOfNotNull(p.releaseInfo, p.genres.firstOrNull()).joinToString(" · ").ifBlank { null },
                genres = p.genres,
            )
        }
        val nextUp = cache.getNextUpSnapshot().filter { it.hasAired }.sortedByDescending { it.lastWatched }.take(2).mapNotNull { n ->
            val url = n.backdrop?.takeIf { it.isNotBlank() }?.let(::hiRes) ?: return@mapNotNull null
            ArtItem(
                ArtLayerStore.keyFor(url), ArtSource.CONTINUE_WATCHING, url, n.logo,
                listOfNotNull("Up next", episode(n.season, n.episode)).joinToString(" · "),
                n.name, listOfNotNull(n.releaseInfo, n.genres.firstOrNull()).joinToString(" · ").ifBlank { null },
                genres = n.genres,
            )
        }
        inProgress + nextUp
    }.onFailure { Log.w(TAG, "continue watching", it) }.getOrDefault(emptyList())

    /**
     * Cinemeta's "top" movies and series (the add-on the launcher ships with): their metahub
     * backgrounds come in 3840x2160 ("large"). Fetched only while dreaming, at most twice a day.
     */
    private fun popularArt(allowNetwork: Boolean): List<ArtItem> {
        // A list saved before it carried every genre (the layouts pick their letterforms by genre) is stale.
        val fresh = popularFile.exists() && System.currentTimeMillis() - popularFile.lastModified() < POPULAR_TTL_MS &&
            runCatching { popularFile.readText().contains("\"genres\"") }.getOrDefault(false)
        if (!fresh && allowNetwork) fetchPopular()?.let { popularFile.parentFile?.mkdirs(); popularFile.writeText(it.toString()) }
        val arr = runCatching { JSONArray(popularFile.readText()) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val bg = o.optString("background").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val url = hiRes(bg)
            // No "Popular film" label. The meta line ("2026 · Drama · 53 min") is shown only
            // attached to the title (under its logo, or as the Cover coverline), never on its own.
            ArtItem(
                ArtLayerStore.keyFor(url), ArtSource.POPULAR, url, o.optString("logo").takeIf { it.isNotBlank() },
                eyebrow = "",
                title = o.optString("name"),
                meta = metaLine(o),
                genres = o.optJSONArray("genres")?.let { g -> (0 until g.length()).map { g.optString(it) }.filter { it.isNotBlank() } }.orEmpty(),
            )
        }
    }

    private fun fetchPopular(): JSONArray? = runCatching {
        val http = entry.screensaverHttp()
        val movies = catalog(http, "movie")
        val series = catalog(http, "series")
        val out = JSONArray()
        for (i in 0 until maxOf(movies.size, series.size)) {
            movies.getOrNull(i)?.let(out::put)
            series.getOrNull(i)?.let(out::put)
            if (out.length() >= POPULAR_COUNT) break
        }
        out
    }.onFailure { Log.w(TAG, "popular catalogue: ${it.message}") }.getOrNull()

    private fun catalog(http: OkHttpClient, type: String): List<JSONObject> {
        val req = Request.Builder().url("$CINEMETA/catalog/$type/top.json").build()
        val body = http.newCall(req).execute().use { if (it.isSuccessful) it.body?.string() else null } ?: return emptyList()
        val metas = JSONObject(body).optJSONArray("metas") ?: return emptyList()
        return (0 until metas.length()).mapNotNull { i ->
            val m = metas.optJSONObject(i) ?: return@mapNotNull null
            if (m.optString("background").isBlank()) return@mapNotNull null
            JSONObject().put("type", type).put("name", m.optString("name")).put("background", m.optString("background"))
                .put("logo", m.optString("logo")).put("releaseInfo", m.optString("releaseInfo"))
                .put("genre", m.optJSONArray("genres")?.optString(0).orEmpty()).put("runtime", m.optString("runtime"))
                .put("genres", m.optJSONArray("genres") ?: org.json.JSONArray())
        }.take(POPULAR_COUNT / 2)
    }

    /**
     * "2026 · Drama · 53 min": the year alone (no open "2026–" range dash), the first genre and
     * the runtime, whichever are there; null when none are.
     */
    private fun metaLine(o: JSONObject): String? {
        val year = Regex("""\d{4}""").find(o.optString("releaseInfo"))?.value
        val genre = o.optString("genre").takeIf { it.isNotBlank() }
        val runtime = o.optString("runtime").takeIf { it.isNotBlank() && it.any(Char::isDigit) }
        return listOfNotNull(year, genre, runtime).joinToString(" · ").ifBlank { null }
    }

    /** The live followed game (scoreboard), the left corner note and the next followed game. */
    fun context(currentArt: ArtItem?): ScreensaverContext {
        val now = System.currentTimeMillis()
        val sports = runCatching { entry.screensaverSports() }.getOrNull()
        val follows = sports?.follows?.value ?: SportsFollows()
        val mine = if (sports == null || follows.teams.isEmpty() && follows.leagues.isEmpty()) emptyList() else
            sports.known.value.filter { ev -> isFollowed(ev, follows) }
        val live = mine.filter { it.state == GameState.LIVE }.minByOrNull { it.startMs }
        val next = mine.filter { it.state == GameState.PRE && it.startMs in now..(now + 7 * DAY_MS) }.minByOrNull { it.startMs }
        val liveGame = live?.let(::liveGame)
        val left = when {
            live != null -> ContextNote(
                eyebrow = "Live · " + headline(live),
                line = scoreLine(live),
                live = true,
            )
            next != null -> ContextNote(
                eyebrow = listOfNotNull(whenLabel(next.startMs), leagueShort(next)).joinToString(" · "),
                line = versus(next),
            )
            else -> nextPlanned(currentArt)
        }
        val nextLive = next?.let {
            ContextNote("Next live", versus(it) + "  " + listOfNotNull(leagueName(it), whenLabel(it.startMs)).joinToString(" · "))
        }
        return ScreensaverContext(live = liveGame, left = left, nextLive = nextLive)
    }

    private fun nextPlanned(currentArt: ArtItem?): ContextNote? {
        val now = System.currentTimeMillis()
        val e = runCatching { entry.screensaverCalendar().state.value.entries }.getOrDefault(emptyList()).asSequence()
            .filter { it.kind != CalendarKind.GAME && it.followed && !it.watched }
            .filter { (it.airMs ?: 0L) in now..(now + 7 * DAY_MS) }
            .filter { currentArt?.title != it.title }
            .minByOrNull { it.airMs ?: Long.MAX_VALUE } ?: return null
        return ContextNote(
            eyebrow = listOfNotNull(whenLabel(e.airMs!!), e.episodeCode?.replace(" · ", " ")).joinToString(" · "),
            line = e.title,
        )
    }

    private fun isFollowed(ev: SportsEvent, f: SportsFollows): Boolean =
        ev.leagueId in f.leagues || ev.sides.any { f.followsTeam(ev.leagueId, it.team.id) }

    private fun sport(ev: SportsEvent): Sport? = SportsCatalog.league(ev.leagueId)?.sport
    private fun ordered(ev: SportsEvent): List<Side> = sport(ev)?.let { ev.ordered(it) } ?: ev.sides
    private fun versus(ev: SportsEvent): String = ordered(ev).joinToString(" v ") { it.team.name }.ifBlank { ev.title }
    private fun leagueShort(ev: SportsEvent): String? = SportsCatalog.league(ev.leagueId)?.short
    private fun leagueName(ev: SportsEvent): String? = SportsCatalog.league(ev.leagueId)?.name
    private fun headline(ev: SportsEvent): String = listOfNotNull(versus(ev), ev.note ?: ev.subtitle).joinToString(" · ")

    private fun scoreLine(ev: SportsEvent): String {
        val sides = ordered(ev)
        val scores = sides.joinToString("  ·  ") { s -> listOfNotNull(s.team.abbr.ifBlank { s.team.name }, s.score).joinToString(" ") }
        return listOfNotNull(scores, ev.status?.takeIf { it.isNotBlank() }).joinToString("  ·  ")
    }

    private fun liveGame(ev: SportsEvent): LiveGame? {
        val sides = ordered(ev)
        if (sides.size != 2) return null
        val cricket = sport(ev) == Sport.CRICKET
        return if (cricket) {
            // The batting side leads (onOffense, or the one with the latest innings).
            val lead = sides.firstOrNull { it.onOffense } ?: sides.lastOrNull { !it.score.isNullOrBlank() } ?: sides[0]
            val other = sides.first { it !== lead }
            val (big, rest) = splitScore(lead.score)
            val (oScore, oRest) = splitScore(other.score)
            LiveGame(
                id = ev.id, heading = headline(ev), bigScore = big ?: "0",
                leadName = lead.team.name, leadColor = lead.team.color, leadTag = "Batting", leadDetail = rest,
                otherName = other.team.name, otherColor = other.team.color, otherScore = oScore, otherDetail = oRest,
                situation = ev.situation ?: ev.status, progress = ev.progress,
            )
        } else {
            val a = sides[0]; val b = sides[1]
            LiveGame(
                id = ev.id, heading = headline(ev),
                bigScore = "${splitScore(a.score).first ?: "0"}-${splitScore(b.score).first ?: "0"}",
                leadName = a.team.name, leadColor = a.team.color, leadTag = ev.status, leadDetail = null,
                otherName = b.team.name, otherColor = b.team.color, otherScore = null, otherDetail = null,
                situation = ev.situation, progress = ev.progress,
            )
        }
    }

    /** "245/6 (42.3 ov)" -> "245/6" and "42.3 ov". */
    private fun splitScore(score: String?): Pair<String?, String?> {
        val s = score?.trim().orEmpty()
        val m = Regex("""^\d+(/\d+)?""").find(s) ?: return null to s.ifBlank { null }
        val rest = s.substring(m.range.last + 1).trim().trim('(', ')', ' ').ifBlank { null }
        return m.value to rest
    }

    private fun episode(season: Int?, episode: Int?): String? =
        if (season != null && episode != null && season > 0) "S$season E$episode" else null

    /** "Tonight 8 pm", "Today 14:00", "Tomorrow 20:00", "Sat 21:00", "12 Dec". */
    fun whenLabel(ms: Long): String {
        val t = Instant.ofEpochMilli(ms).atZone(zone)
        val today = LocalDate.now(zone)
        val time = timeText(ms)
        return when (t.toLocalDate()) {
            today -> (if (t.hour >= 17) "Tonight " else "Today ") + time
            today.plusDays(1) -> "Tomorrow $time"
            in today..today.plusDays(6) -> t.format(DateTimeFormatter.ofPattern("EEE", Locale.getDefault())) + " " + time
            else -> t.format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))
        }
    }

    private fun dayLabel(day: LocalDate): String {
        val today = LocalDate.now(zone)
        return when (day) {
            today -> "Today"
            today.plusDays(1) -> "Tomorrow"
            else -> day.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()))
        }
    }

    fun timeText(ms: Long): String {
        val t = Instant.ofEpochMilli(ms).atZone(zone)
        return if (DateFormat.is24HourFormat(context)) t.format(DateTimeFormatter.ofPattern("HH:mm"))
        else if (t.minute == 0) t.format(DateTimeFormatter.ofPattern("h a", Locale.getDefault())).lowercase(Locale.getDefault())
        else t.format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())).lowercase(Locale.getDefault())
    }

    companion object {
        private const val TAG = "ScreensaverSources"
        private const val CINEMETA = "https://v3-cinemeta.strem.io"
        private const val POPULAR_TTL_MS = 12 * 60 * 60 * 1000L
        private const val POPULAR_COUNT = 12
        private const val HOUR_MS = 60 * 60 * 1000L
        private const val DAY_MS = 24 * HOUR_MS
        private val METAHUB_SIZE = Regex("""/background/(small|medium)/""")
        private val TMDB_SIZE = Regex("""/t/p/w\d+/""")

        /** The largest copy of a backdrop: metahub "large" (3840x2160), TMDB "original". */
        fun hiRes(url: String): String = when {
            "images.metahub.space" in url -> url.replace(METAHUB_SIZE, "/background/large/")
            "image.tmdb.org" in url -> url.replace(TMDB_SIZE, "/t/p/original/")
            else -> url
        }
    }
}
