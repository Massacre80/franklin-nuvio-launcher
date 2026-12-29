package com.nuvio.tv.livetv.ui

import com.nuvio.tv.livetv.data.LiveTvPreferences
import com.nuvio.tv.livetv.data.LiveTvRepository
import com.nuvio.tv.livetv.model.GuideChannelFilters
import com.nuvio.tv.livetv.model.encodeMore
import com.nuvio.tv.livetv.model.withMore
import com.nuvio.tv.livetv.model.GuideChannelLanguages
import com.nuvio.tv.livetv.model.GuideListings
import com.nuvio.tv.livetv.model.LiveChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch

internal data class GuideFilterCoverage(
    val listingByKey: Map<String, GuideListings>? = null,
    val checking: Boolean = false
) {
    fun includes(key: String, requested: GuideListings): Boolean =
        requested == GuideListings.ALL || listingByKey?.let { (it[key] ?: GuideListings.MISSING) == requested } == true
}

/** One set of filters and scan results for the guide and Settings, across navigation. */
internal class GuideFilterSession(
    repository: LiveTvRepository,
    private val prefs: LiveTvPreferences,
    /** The saved filters, when the settings have been read already (null: not yet). */
    saved: GuideChannelFilters? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val filters = MutableStateFlow(saved ?: GuideChannelFilters())
    private val savedRead = MutableStateFlow(saved != null)
    val selection = filters.asStateFlow()

    /**
     * [selection], from the moment it holds the saved filters. Before they are read it is "no
     * filters": the guide's lists built from that came out unfiltered first (every channel, then
     * the filtered ones a moment later), so the lists wait for this one.
     */
    val savedSelection = combine(filters, savedRead) { f, read -> f.takeIf { read } }.filterNotNull()

    init {
        // Kept until cleared (and synced like the other guide choices): follow what's saved.
        scope.launch {
            prefs.settings.map { it.guideChannelFilters() }.distinctUntilChanged().collect {
                filters.value = it
                savedRead.value = true
            }
        }
    }

    fun update(value: GuideChannelFilters) {
        filters.value = value
        scope.launch {
            prefs.updateSettings {
                it.copy(
                    guideFilterLanguage = value.languages.sorted().joinToString(","),
                    guideFilterIncludeUnknown = value.includeUnknown,
                    guideFilterListings = value.listings.name,
                    guideFilterMore = value.encodeMore()
                )
            }
        }
    }

    /** What the filters and category tabs offer, from the playlists' own data (see [GuideFacets]). */
    // The tabs first (from the groups, at once), then every count for the Filters menu.
    // Kept once worked out: opening the guide again doesn't start over.
    val facets = repository.channels.transformLatest { list ->
        emit(GuideFacets.quick(list))
        // The full count goes through every channel. The list changes several times in a row
        // while playlists load: only the one that stays is counted.
        delay(1_500L)
        emit(GuideFacets.count(list))
    }.stateIn(scope, SharingStarted.Lazily, GuideFacetCounts())

    /** A word tab's channels by the guide: showing the word now (checked again every few minutes). */
    val topicAiring = filters.map { it.category }.distinctUntilChanged().transformLatest { category ->
        if (!category.startsWith(GuideFacets.TOPIC)) { emit(emptySet<String>()); return@transformLatest }
        val word = category.removePrefix(GuideFacets.TOPIC)
        while (true) {
            val keys = repository.channels.value.map { it.key }
            val now = System.currentTimeMillis()
            emit(runCatching { repository.searchListings(word, keys, now, now + 60_000L).keys }.getOrDefault(emptySet()))
            delay(5 * 60_000L)
        }
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val languages = facets.map { f -> f.languages.mapTo(HashSet()) { it.key } + GuideChannelLanguages.codes }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), GuideChannelLanguages.codes)

    private class CoverageRequest(
        val enabled: Boolean, val channels: List<LiveChannel>, val loaded: Boolean, val offset: Int
    )

    // The guide's clock belongs to its screen. Align the coverage scan to half-hours even
    // when the Settings dialog is the only subscriber.
    private val halfHours = flow {
        val halfHourMs = 30 * 60_000L
        while (true) {
            val now = System.currentTimeMillis()
            emit(Unit)
            delay(halfHourMs - now % halfHourMs)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val coverage = combine(
        selection.map { it.listings != GuideListings.ALL }.distinctUntilChanged(),
        repository.channels,
        repository.guideGeneration,
        repository.status.map { it.loadedOnce }.distinctUntilChanged(),
        combine(halfHours, prefs.settings.map { it.epgOffsetMinutes }.distinctUntilChanged()) { _, offset -> offset }
    ) { enabled, channels, _, loaded, offset -> CoverageRequest(enabled, channels, loaded, offset) }
        .transformLatest<CoverageRequest, GuideFilterCoverage> { request ->
            emit(GuideFilterCoverage(checking = request.enabled))
            if (request.enabled && request.loaded) {
                val start = System.currentTimeMillis() - request.offset * 60_000L
                val listings = repository.providerGuideCoverage(request.channels, start, start + 24 * 3_600_000L)
                emit(GuideFilterCoverage(listingByKey = listings))
            }
        }.stateIn(scope, SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0), GuideFilterCoverage())
}

internal fun com.nuvio.tv.livetv.model.LiveTvSettings.guideChannelFilters() = GuideChannelFilters(
    languages = guideFilterLanguage.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
    includeUnknown = guideFilterIncludeUnknown,
    listings = GuideListings.entries.firstOrNull { it.name == guideFilterListings } ?: GuideListings.ALL
).withMore(guideFilterMore)
