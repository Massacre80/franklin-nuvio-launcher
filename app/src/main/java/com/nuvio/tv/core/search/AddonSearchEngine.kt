package com.nuvio.tv.core.search

import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.poster.CustomPosterScreen
import com.nuvio.tv.core.util.isUnreleased
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.mediaserver.ServerCatalog
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.CatalogDescriptor
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.catalogRowLegacyKey
import com.nuvio.tv.domain.model.catalogTypeKey
import com.nuvio.tv.domain.model.enabledAddons
import com.nuvio.tv.domain.model.skipStep
import com.nuvio.tv.domain.model.supportsExtra
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.domain.repository.CatalogRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReferenceArray
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A catalog is only searchable if a search is all it needs. One that also requires something we
 * cannot supply, a mandatory genre for instance, answers with an error or nothing at all, so
 * querying it just costs a request and leaves a row that never fills in.
 */
fun CatalogDescriptor.isAddonSearchable(): Boolean =
    supportsExtra("search") &&
        extra.none { property ->
            property.isRequired && !property.name.equals("search", ignoreCase = true)
        }

/** Every searchable catalog of [this] add-ons, in add-on manifest order. */
fun List<Addon>.addonSearchTargets(): List<Pair<Addon, CatalogDescriptor>> =
    flatMap { addon ->
        addon.catalogs
            .filter { catalog -> catalog.isAddonSearchable() }
            .map { catalog -> addon to catalog }
    }

/** One search result and the add-on catalog it came from. */
data class AddonSearchHit(
    val item: MetaPreview,
    val addonId: String,
    val addonName: String,
    val addonBaseUrl: String,
    val catalogId: String,
    val catalogName: String
)

/**
 * The add-on search the Search screen runs, for callers without a screen (the assistant's search
 * provider). Same add-ons (enabled installed add-ons plus media-server catalogs), same
 * searchable-catalog rule and the same catalog request.
 */
@Singleton
class AddonSearchEngine @Inject constructor(
    private val addonRepository: AddonRepository,
    private val catalogRepository: CatalogRepository,
    private val serverCatalog: ServerCatalog,
    private val layoutPreferenceDataStore: LayoutPreferenceDataStore
) {
    /** The add-ons a search goes to: enabled installed add-ons, then media-server catalogs. */
    suspend fun searchAddons(): List<Addon> =
        addonRepository.getInstalledAddons().first().enabledAddons() + serverCatalog.searchAddons.first()

    /**
     * Searches every searchable catalog at once and returns what came back within [timeoutMs]
     * (a slow add-on never holds up the others), in add-on manifest order. Duplicates across
     * catalogs are left in: callers decide how to merge them.
     *
     * @param type only catalogs of this type ("movie", "series"), or every type when null.
     * @param homeCatalogsOnly leaves out catalogs hidden on Home (Home's own keys, current and legacy).
     */
    suspend fun search(
        query: String,
        type: String? = null,
        homeCatalogsOnly: Boolean = false,
        timeoutMs: Long,
        fastSettleMs: Long = 1_200L
    ): List<AddonSearchHit> = coroutineScope {
        val q = query.trim()
        if (q.isEmpty()) return@coroutineScope emptyList()
        val addons = searchAddons()
        val disabledKeys = if (homeCatalogsOnly) {
            layoutPreferenceDataStore.disabledHomeCatalogKeys.first().toSet()
        } else {
            emptySet()
        }
        val hideUnreleased = runCatching { layoutPreferenceDataStore.hideUnreleasedContent.first() }.getOrDefault(false)
        val wantedType = type?.trim()?.takeIf { it.isNotEmpty() }?.let(::catalogTypeKey)
        val targets = addons.addonSearchTargets().filter { (addon, catalog) ->
            (wantedType == null || catalogTypeKey(catalog.apiType) == wantedType) &&
                !isHiddenOnHome(addon, catalog, disabledKeys)
        }
        if (targets.isEmpty()) return@coroutineScope emptyList()

        val results = AtomicReferenceArray<List<AddonSearchHit>>(targets.size)
        val gotFirstHits = AtomicBoolean(false)
        val firstHitSignal = CompletableDeferred<Unit>()
        val jobs = targets.mapIndexed { index, (addon, catalog) ->
            launch(Dispatchers.IO) {
                val hits = try {
                    fetch(addon, catalog, q)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                if (hits != null) {
                    results.set(index, hits)
                    if (hits.isNotEmpty() && gotFirstHits.compareAndSet(false, true)) {
                        firstHitSignal.complete(Unit)
                    }
                }
            }
        }
        val allDone = launch { jobs.joinAll() }
        // Wait for either all catalogs to complete, or (fastSettleMs after the first non-empty hit),
        // bounded by hard timeoutMs so one slow/dead add-on never stalls voice search for 6 s.
        withTimeoutOrNull(timeoutMs) {
            if (fastSettleMs in 1 until timeoutMs) {
                val settleTimer = launch {
                    firstHitSignal.await()
                    delay(fastSettleMs)
                }
                select<Unit> {
                    allDone.onJoin { }
                    settleTimer.onJoin { }
                }
                settleTimer.cancel()
            } else {
                allDone.join()
            }
        }
        allDone.cancel()
        jobs.forEach { if (it.isActive) it.cancel() }

        val today = LocalDate.now()
        (0 until targets.size).flatMap { results.get(it).orEmpty() }
            .filter { !hideUnreleased || !it.item.isUnreleased(today) }
    }

    private suspend fun fetch(addon: Addon, catalog: CatalogDescriptor, query: String): List<AddonSearchHit>? {
        val result = catalogRepository.getCatalog(
            addonBaseUrl = addon.baseUrl,
            addonId = addon.id,
            addonName = addon.displayName,
            catalogId = catalog.id,
            catalogName = catalog.name,
            type = catalog.apiType,
            skip = 0,
            skipStep = catalog.skipStep(),
            extraArgs = mapOf("search" to query),
            supportsSkip = catalog.supportsExtra("skip"),
            posterScreen = CustomPosterScreen.SEARCH
        ).first { it !is NetworkResult.Loading }
        val row = (result as? NetworkResult.Success)?.data ?: return null
        return row.items.map { item ->
            AddonSearchHit(
                item = item,
                addonId = addon.id,
                addonName = addon.displayName,
                addonBaseUrl = addon.baseUrl,
                catalogId = catalog.id,
                catalogName = catalog.name
            )
        }
    }

    /** Home's rule for a catalog switched off there (HomeViewModel.isCatalogDisabled). */
    private fun isHiddenOnHome(addon: Addon, catalog: CatalogDescriptor, disabledKeys: Set<String>): Boolean {
        if (disabledKeys.isEmpty()) return false
        val key = "${addon.baseUrl}_${catalogTypeKey(catalog.apiType)}_${catalog.id}_${catalog.name}"
        if (key in disabledKeys) return true
        return catalogRowLegacyKey(addon.id, catalog.apiType, catalog.id) in disabledKeys
    }
}
