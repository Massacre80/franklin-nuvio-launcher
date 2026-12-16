package com.nuvio.tv.screensaver

import android.content.Context
import android.text.format.DateFormat
import android.util.Log
import com.nuvio.tv.data.local.ContinueWatchingEnrichmentCache
import com.nuvio.tv.data.local.WatchProgressPreferences
import com.nuvio.tv.data.local.WatchedItemsPreferences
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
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
    fun screensaverWatchProgress(): WatchProgressPreferences
    fun screensaverWatchedItems(): WatchedItemsPreferences
    fun screensaverHttp(): OkHttpClient
}

/**
 * Builds the screensaver's artwork list and its small context notes from the launcher's own data:
 * Continue Watching (in-progress + up next), Recently Watched (completed history + watched marks),
 * the Calendar (followed shows, belled films), the user's teams, and Cinemeta's popular catalogue
 * (refreshed every [POPULAR_TTL_MS] and ranked toward the user's watched genres).
 */
internal class ScreensaverSources(private val context: Context, private val entry: ScreensaverEntryPoint) {
    private val zone: ZoneId get() = ZoneId.systemDefault()
    private val cacheDir = File(context.cacheDir, "screensaver")
    private val popularFile = File(cacheDir, "popular.json")
    private val watchedMetaFile = File(cacheDir, "watched_meta.json")

    fun start() {
        // Both are idempotent and already running whenever the launcher has been opened; they
        // read their disk caches first and keep their own network schedule.
        runCatching { entry.screensaverCalendar().start() }
        runCatching { entry.screensaverSports().start() }
    }

    /** True when the 12-hour popular catalogue cache is missing, corrupt, or expired. */
    fun isPopularStale(): Boolean {
        if (!popularFile.exists()) return true
        if (System.currentTimeMillis() - popularFile.lastModified() >= POPULAR_TTL_MS) return true
        return !runCatching { popularFile.readText().contains("\"genres\"") }.getOrDefault(false)
    }

    /**
     * Personal art first (continue watching, recently watched, calendar), then taste-ranked
     * popular titles, then the built-in pack.
     */
    suspend fun pool(allowNetwork: Boolean): List<ArtItem> {
        val out = ArrayList<ArtItem>()
        val seenIds = HashSet<String>()
        val seenTitles = HashSet<String>()

        val cw = continueWatchingArt(seenIds, seenTitles)
        out += cw
        val watched = watchedArt(allowNetwork, seenIds, seenTitles)
        out += watched
        val cal = calendarArt(seenTitles)
        out += cal

        val tasteGenres = buildTasteProfile(cw + watched)
        out += popularArt(allowNetwork, tasteGenres)
        out += ArtLayerStore.PACK.map {
            ArtItem(it.key, ArtSource.PACK, null, null, it.credit, it.title)
        }
        return out.distinctBy { it.key }
    }

    private fun calendarArt(seenTitles: MutableSet<String>): List<ArtItem> {
        val now = System.currentTimeMillis()
        val until = now + 7 * DAY_MS
        val wanted = setOf(CalendarReason.BELL, CalendarReason.LIBRARY, CalendarReason.WATCHING)
        return entry.screensaverCalendar().state.value.entries.asSequence()
            .filter { it.kind != CalendarKind.GAME && !it.background.isNullOrBlank() && !it.watched }
            .filter { e -> e.reasons.any { it in wanted } }
            .filter { e -> (e.airMs ?: e.day.atStartOfDay(zone).toInstant().toEpochMilli()) in (now - 6 * HOUR_MS)..until }
            .sortedBy { it.airMs ?: Long.MAX_VALUE }
            .filter { e -> seenTitles.add(normalizeTitle(e.title)) }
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

    private suspend fun continueWatchingArt(
        seenIds: MutableSet<String>,
        seenTitles: MutableSet<String>,
    ): List<ArtItem> = runCatching {
        val out = ArrayList<ArtItem>()
        val cache = entry.screensaverContinueWatching()

        cache.getInProgressSnapshot()
            .sortedByDescending { it.lastWatched }
            .take(4)
            .forEach { p ->
                val url = p.backdrop?.takeIf { it.isNotBlank() }?.let(::hiRes) ?: return@forEach
                seenIds.add(p.contentId.lowercase(Locale.ROOT))
                seenTitles.add(normalizeTitle(p.name))
                out += ArtItem(
                    key = ArtLayerStore.keyFor(url),
                    source = ArtSource.CONTINUE_WATCHING,
                    imageUrl = url,
                    logoUrl = p.logo?.takeIf { it.isNotBlank() },
                    eyebrow = listOfNotNull("Continue watching", episode(p.season, p.episode)).joinToString(" · "),
                    title = p.name,
                    meta = listOfNotNull(yearOf(p.releaseInfo), p.genres.firstOrNull()).joinToString(" · ").ifBlank { null },
                    genres = p.genres,
                )
            }

        cache.getNextUpSnapshot()
            .filter { it.hasAired }
            .sortedByDescending { it.lastWatched }
            .take(3)
            .forEach { n ->
                val idKey = n.contentId.lowercase(Locale.ROOT)
                if (idKey in seenIds) return@forEach
                val url = n.backdrop?.takeIf { it.isNotBlank() }?.let(::hiRes) ?: return@forEach
                seenIds.add(idKey)
                seenTitles.add(normalizeTitle(n.name))
                out += ArtItem(
                    key = ArtLayerStore.keyFor(url),
                    source = ArtSource.CONTINUE_WATCHING,
                    imageUrl = url,
                    logoUrl = n.logo?.takeIf { it.isNotBlank() },
                    eyebrow = listOfNotNull("Up next", episode(n.season, n.episode)).joinToString(" · "),
                    title = n.name,
                    meta = listOfNotNull(yearOf(n.releaseInfo), n.genres.firstOrNull()).joinToString(" · ").ifBlank { null },
                    genres = n.genres,
                )
            }

        // Catch freshly paused items in WatchProgressPreferences even before Home enriches its CW cache.
        val recentProgress = withTimeoutOrNull(DATASTORE_TIMEOUT_MS) {
            entry.screensaverWatchProgress().allProgress.first()
        }.orEmpty()
        recentProgress.asSequence()
            .filter { it.isInProgress() }
            .sortedByDescending { it.lastWatched }
            .forEach { wp ->
                if (out.size >= MAX_CONTINUE_WATCHING) return@forEach
                val idKey = wp.contentId.lowercase(Locale.ROOT)
                if (idKey in seenIds) return@forEach
                val url = wp.backdrop?.takeIf { it.isNotBlank() }?.let(::hiRes) ?: return@forEach
                seenIds.add(idKey)
                seenTitles.add(normalizeTitle(wp.name))
                out += ArtItem(
                    key = ArtLayerStore.keyFor(url),
                    source = ArtSource.CONTINUE_WATCHING,
                    imageUrl = url,
                    logoUrl = wp.logo?.takeIf { it.isNotBlank() },
                    eyebrow = listOfNotNull("Continue watching", episode(wp.season, wp.episode)).joinToString(" · "),
                    title = wp.name,
                    meta = null,
                )
            }

        out
    }.onFailure { Log.w(TAG, "continue watching", it) }.getOrDefault(emptyList())

    /**
     * Recently watched movies and shows from [WatchProgressPreferences] (completed entries with
     * full backdrop/logo) plus [WatchedItemsPreferences] (enriched via Cinemeta metadata cache
     * when [allowNetwork] is true).
     */
    private suspend fun watchedArt(
        allowNetwork: Boolean,
        seenIds: MutableSet<String>,
        seenTitles: MutableSet<String>,
    ): List<ArtItem> = runCatching {
        val out = ArrayList<ArtItem>()
        val metaCache = readWatchedMetaCache()
        var metaCacheDirty = false

        val recentProgress = withTimeoutOrNull(DATASTORE_TIMEOUT_MS) {
            entry.screensaverWatchProgress().allProgress.first()
        }.orEmpty()

        // 1. Completed items from WatchProgressPreferences (already carry backdrop + logo locally).
        recentProgress.asSequence()
            .filter { it.isCompleted() }
            .sortedByDescending { it.lastWatched }
            .forEach { wp ->
                if (out.size >= MAX_WATCHED) return@forEach
                val idKey = wp.contentId.lowercase(Locale.ROOT)
                if (idKey in seenIds) return@forEach
                val cached = resolveWatchedMeta(wp.contentId, wp.contentType, metaCache, allowNetwork)?.also {
                    if (it.second) metaCacheDirty = true
                }?.first
                val rawBg = wp.backdrop?.takeIf { it.isNotBlank() }
                    ?: cached?.optString("background")?.takeIf { it.isNotBlank() }
                    ?: return@forEach
                val url = hiRes(rawBg)
                val logo = wp.logo?.takeIf { it.isNotBlank() }
                    ?: cached?.optString("logo")?.takeIf { it.isNotBlank() }
                val genres = cached?.let(::parseGenres).orEmpty()
                val meta = cached?.let(::metaLine)
                seenIds.add(idKey)
                seenTitles.add(normalizeTitle(wp.name))
                out += ArtItem(
                    key = ArtLayerStore.keyFor(url),
                    source = ArtSource.WATCHED,
                    imageUrl = url,
                    logoUrl = logo,
                    eyebrow = "Recently watched",
                    title = wp.name,
                    meta = meta,
                    genres = genres,
                )
            }

        // 2. Items explicitly marked watched (or synced from Trakt/Simkl) in WatchedItemsPreferences.
        val watchedItems = withTimeoutOrNull(DATASTORE_TIMEOUT_MS) {
            entry.screensaverWatchedItems().getAllItems()
        }.orEmpty()

        val uniqueWatched = watchedItems
            .groupBy { it.contentId.lowercase(Locale.ROOT) }
            .values
            .map { group -> group.maxBy { it.watchedAt } }
            .sortedByDescending { it.watchedAt }

        for (w in uniqueWatched) {
            if (out.size >= MAX_WATCHED) break
            val idKey = w.contentId.lowercase(Locale.ROOT)
            if (idKey in seenIds) continue
            val resolved = resolveWatchedMeta(w.contentId, w.contentType, metaCache, allowNetwork)
            if (resolved?.second == true) metaCacheDirty = true
            val cached = resolved?.first ?: continue
            val rawBg = cached.optString("background").takeIf { it.isNotBlank() } ?: continue
            val url = hiRes(rawBg)
            val title = w.title.ifBlank { cached.optString("name") }.ifBlank { continue }
            seenIds.add(idKey)
            seenTitles.add(normalizeTitle(title))
            out += ArtItem(
                key = ArtLayerStore.keyFor(url),
                source = ArtSource.WATCHED,
                imageUrl = url,
                logoUrl = cached.optString("logo").takeIf { it.isNotBlank() },
                eyebrow = "Recently watched",
                title = title,
                meta = metaLine(cached) ?: yearOf(w.releaseInfo),
                genres = parseGenres(cached),
            )
        }

        if (metaCacheDirty) {
            pruneWatchedMetaCache(metaCache)
            runCatching { ArtLayerStore.writeTextAtomically(watchedMetaFile, metaCache.toString()) }
                .onFailure { Log.w(TAG, "save watched meta cache", it) }
        }
        out
    }.onFailure { Log.w(TAG, "watched history", it) }.getOrDefault(emptyList())

    private fun readWatchedMetaCache(): JSONObject =
        runCatching {
            if (watchedMetaFile.exists()) JSONObject(watchedMetaFile.readText()) else JSONObject()
        }.getOrDefault(JSONObject())

    private fun pruneWatchedMetaCache(cache: JSONObject) {
        val now = System.currentTimeMillis()
        val stale = ArrayList<String>()
        val keys = cache.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val o = cache.optJSONObject(k)
            if (o == null || now - o.optLong("ts", 0L) > WATCHED_META_TTL_MS) stale += k
        }
        stale.forEach { cache.remove(it) }
    }

    /**
     * Resolves Cinemeta metadata (high-res background, logo, genres, releaseInfo) for an IMDB ID
     * (`tt...`) from [cache], fetching once over the network if [allowNetwork] is true.
     * Returns `(json, cacheMutated)`.
     */
    private fun resolveWatchedMeta(
        contentId: String,
        contentType: String,
        cache: JSONObject,
        allowNetwork: Boolean,
    ): Pair<JSONObject, Boolean>? {
        val imdbId = contentId.substringBefore(':').trim()
        if (!imdbId.startsWith("tt") || imdbId.length < 5) return null
        val type = if (contentType.equals("series", ignoreCase = true) || contentType.equals("tv", ignoreCase = true)) {
            "series"
        } else {
            "movie"
        }
        val cacheKey = "$type:$imdbId"
        val existing = cache.optJSONObject(cacheKey)
        if (existing != null && System.currentTimeMillis() - existing.optLong("ts", 0L) < WATCHED_META_TTL_MS) {
            return existing to false
        }
        if (!allowNetwork) return existing?.let { it to false }

        val fetched = fetchCinemetaMeta(type, imdbId) ?: return existing?.let { it to false }
        cache.put(cacheKey, fetched)
        return fetched to true
    }

    private fun fetchCinemetaMeta(type: String, imdbId: String): JSONObject? = runCatching {
        val req = Request.Builder().url("$CINEMETA/meta/$type/$imdbId.json").build()
        val body = entry.screensaverHttp().newCall(req).execute().use {
            if (it.isSuccessful) it.body?.string() else null
        } ?: return null
        val m = JSONObject(body).optJSONObject("meta") ?: return null
        val bg = m.optString("background")
        if (bg.isBlank()) return null
        val genres = m.optJSONArray("genres") ?: JSONArray()
        JSONObject()
            .put("ts", System.currentTimeMillis())
            .put("name", m.optString("name"))
            .put("background", bg)
            .put("logo", m.optString("logo"))
            .put("releaseInfo", m.optString("releaseInfo"))
            .put("genre", genres.optString(0).orEmpty())
            .put("runtime", m.optString("runtime"))
            .put("genres", genres)
    }.onFailure { Log.w(TAG, "cinemeta meta $type/$imdbId: ${it.message}") }.getOrNull()

    /**
     * Builds a normalized genre affinity map (lowercase genre -> weight) from the user's
     * Continue Watching and Recently Watched items.
     */
    private fun buildTasteProfile(personalItems: List<ArtItem>): Map<String, Float> {
        if (personalItems.isEmpty()) return emptyMap()
        val counts = HashMap<String, Float>()
        for (item in personalItems) {
            val weight = if (item.source == ArtSource.CONTINUE_WATCHING) 1.5f else 1.0f
            for (g in item.genres) {
                val key = g.trim().lowercase(Locale.ROOT)
                if (key.isNotEmpty()) counts[key] = (counts[key] ?: 0f) + weight
            }
        }
        val maxVal = counts.values.maxOrNull() ?: return emptyMap()
        if (maxVal <= 0f) return emptyMap()
        return counts.mapValues { (_, v) -> v / maxVal }
    }

    /**
     * Cinemeta's "top" movies and series (the add-on the launcher ships with): their metahub
     * backgrounds come in 3840x2160 ("large"). Refreshed every 12h by the background job or
     * while dreaming, and boosted toward the user's watched genres.
     */
    private fun popularArt(allowNetwork: Boolean, tasteGenres: Map<String, Float>): List<ArtItem> {
        if (isPopularStale() && allowNetwork) {
            fetchPopular()?.let { arr ->
                runCatching { ArtLayerStore.writeTextAtomically(popularFile, arr.toString()) }
                    .onFailure { Log.w(TAG, "save popular catalogue", it) }
            }
        }
        val arr = runCatching { JSONArray(popularFile.readText()) }.getOrNull() ?: return emptyList()
        val raw = (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val bg = o.optString("background").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val url = hiRes(bg)
            // No "Popular film" label. The meta line ("2026 · Drama · 53 min") is shown only
            // attached to the title (under its logo, or as the Cover coverline), never on its own.
            ArtItem(
                key = ArtLayerStore.keyFor(url),
                source = ArtSource.POPULAR,
                imageUrl = url,
                logoUrl = o.optString("logo").takeIf { it.isNotBlank() },
                eyebrow = "",
                title = o.optString("name"),
                meta = metaLine(o),
                genres = parseGenres(o),
            )
        }
        if (tasteGenres.isEmpty()) return raw.take(POPULAR_POOL_LIMIT)
        return raw.withIndex()
            .sortedByDescending { (idx, item) ->
                val affinity = item.genres.sumOf { g ->
                    (tasteGenres[g.trim().lowercase(Locale.ROOT)] ?: 0f).toDouble()
                }
                // Blend user genre affinity with Cinemeta popularity rank so taste matches float up
                // while keeping diverse top titles in rotation.
                affinity * 2.0 - idx * 0.12
            }
            .map { it.value }
            .take(POPULAR_POOL_LIMIT)
    }

    private fun fetchPopular(): JSONArray? = runCatching {
        val http = entry.screensaverHttp()
        val movies = catalog(http, "movie")
        val series = catalog(http, "series")
        val out = JSONArray()
        for (i in 0 until maxOf(movies.size, series.size)) {
            movies.getOrNull(i)?.let(out::put)
            series.getOrNull(i)?.let(out::put)
            if (out.length() >= POPULAR_FETCH_COUNT) break
        }
        if (out.length() == 0) null else out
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
                .put("genres", m.optJSONArray("genres") ?: JSONArray())
        }.take(POPULAR_FETCH_COUNT / 2)
    }

    private fun parseGenres(o: JSONObject): List<String> =
        o.optJSONArray("genres")?.let { g ->
            (0 until g.length()).map { g.optString(it) }.filter { it.isNotBlank() }
        }.orEmpty()

    private fun yearOf(releaseInfo: String?): String? =
        releaseInfo?.let { YEAR_REGEX.find(it)?.value }

    private fun normalizeTitle(title: String): String =
        title.trim().lowercase(Locale.ROOT)

    /**
     * "2026 · Drama · 53 min": the year alone (no open "2026–" range dash), the first genre and
     * the runtime, whichever are there; null when none are.
     */
    private fun metaLine(o: JSONObject): String? {
        val year = yearOf(o.optString("releaseInfo"))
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
        val m = SCORE_REGEX.find(s) ?: return null to s.ifBlank { null }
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
        const val POPULAR_TTL_MS = 12 * 60 * 60 * 1000L
        private const val WATCHED_META_TTL_MS = 7 * 24 * 60 * 60 * 1000L
        private const val DATASTORE_TIMEOUT_MS = 2_000L
        private const val MAX_CONTINUE_WATCHING = 6
        private const val MAX_WATCHED = 6
        private const val POPULAR_FETCH_COUNT = 24
        private const val POPULAR_POOL_LIMIT = 12
        private const val HOUR_MS = 60 * 60 * 1000L
        private const val DAY_MS = 24 * HOUR_MS
        private val METAHUB_SIZE = Regex("""/background/(small|medium)/""")
        private val TMDB_SIZE = Regex("""/t/p/w\d+/""")
        private val YEAR_REGEX = Regex("""\d{4}""")
        private val SCORE_REGEX = Regex("""^\d+(/\d+)?""")

        /** The largest copy of a backdrop: metahub "large" (3840x2160), TMDB "original". */
        fun hiRes(url: String): String = when {
            "images.metahub.space" in url -> url.replace(METAHUB_SIZE, "/background/large/")
            "image.tmdb.org" in url -> url.replace(TMDB_SIZE, "/t/p/original/")
            else -> url
        }
    }
}
