package com.nuvio.tv.assistant

import android.app.SearchManager
import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.util.Log
import com.nuvio.tv.assistant.AssistantSearchContract as C
import com.nuvio.tv.data.local.AssistantSettings
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Collections

/**
 * Search for the system voice assistant and Android's global search: live channels and what's
 * on, Continue Watching, the Calendar and the installed add-ons' catalogs. Read-only. Columns,
 * paths and parameters are in [AssistantSearchContract].
 *
 * Nothing happens when the provider is created (it is created before the app itself, at every
 * start): the app's objects are only reached on the first query.
 */
class AssistantSearchProvider : ContentProvider() {

    /** Work that may outlive a query's wait (a slow guide read or add-on): abandoned, not awaited. */
    private val workScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var sourcesInstance: AssistantSearchSources? = null

    override fun onCreate(): Boolean = true

    private fun sources(): AssistantSearchSources {
        sourcesInstance?.let { return it }
        return synchronized(this) {
            sourcesInstance ?: run {
                val app = requireNotNull(context).applicationContext
                AssistantSearchSources(app, EntryPointAccessors.fromApplication(app, AssistantEntryPoint::class.java))
                    .also { sourcesInstance = it }
            }
        }
    }

    override fun getType(uri: Uri): String? =
        if (uri.pathSegments.firstOrNull() == C.PATH_SUGGEST) SearchManager.SUGGEST_MIME_TYPE else null

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        queryArgs: Bundle?,
        cancellationSignal: CancellationSignal?
    ): Cursor? {
        val selection = queryArgs?.getString(ContentResolver.QUERY_ARG_SQL_SELECTION)
        val selectionArgs = queryArgs?.getStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS)
        val sortOrder = queryArgs?.getString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER)
        return executeQuery(uri, selection, selectionArgs, sortOrder, cancellationSignal)
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = executeQuery(uri, selection, selectionArgs, sortOrder, cancellationSignal = null)

    private fun executeQuery(
        uri: Uri,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
        cancellationSignal: CancellationSignal?
    ): Cursor? {
        val route = uri.pathSegments.firstOrNull() ?: return null
        val limit = uri.getQueryParameter(C.PARAM_LIMIT)?.trim()?.toIntOrNull()?.coerceIn(1, C.MAX_LIMIT) ?: C.DEFAULT_LIMIT
        // The query: `?q=`, else the path segment after the route, else the selection argument
        // (a searchable that sets searchSuggestSelection).
        val query = (uri.getQueryParameter(C.PARAM_QUERY)
            ?: uri.pathSegments.getOrNull(1)
            ?: selectionArgs?.firstOrNull())
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        return try {
            when (route) {
                C.PATH_SUGGEST -> rows(if (query == null) emptyList() else runBlocking { suggest(query, limit, cancellationSignal) })
                C.PATH_LIVE -> rows(runBlocking {
                    val s = settings()
                    if (!s.liveTv) emptyList() else live(
                        query = query,
                        group = uri.getQueryParameter(C.PARAM_GROUP)?.trim()?.takeIf { it.isNotEmpty() },
                        nowOnly = uri.getQueryParameter(C.PARAM_NOW_ONLY)?.trim().let { it == "1" || it.equals("true", ignoreCase = true) },
                        fromMs = uri.getQueryParameter(C.PARAM_FROM)?.trim()?.toLongOrNull(),
                        toMs = uri.getQueryParameter(C.PARAM_TO)?.trim()?.toLongOrNull(),
                        limit = limit,
                        signal = cancellationSignal
                    )
                })
                C.PATH_CONTINUE -> rows(runBlocking {
                    if (!settings().continueWatching) emptyList() else continueWatching(query, limit, cancellationSignal)
                })
                C.PATH_CALENDAR -> rows(runBlocking {
                    if (!settings().calendar) emptyList() else {
                        val now = System.currentTimeMillis()
                        val from = uri.getQueryParameter(C.PARAM_FROM)?.trim()?.toLongOrNull() ?: (now - 12 * HOUR_MS)
                        val to = uri.getQueryParameter(C.PARAM_TO)?.trim()?.toLongOrNull() ?: (now + 7 * DAY_MS)
                        calendar(from, to, query, limit, cancellationSignal)
                    }
                })
                C.PATH_CATALOG -> rows(runBlocking {
                    val s = settings()
                    if (!s.addons || query == null) emptyList() else catalog(
                        query = query,
                        type = uri.getQueryParameter(C.PARAM_TYPE)?.trim()?.lowercase()?.takeIf { it == "movie" || it == "series" },
                        homeOnly = s.homeCatalogsOnly,
                        limit = limit,
                        signal = cancellationSignal
                    )
                })
                C.PATH_STATUS -> runBlocking { status() }
                else -> null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Query failed: $route", e)
            if (route == C.PATH_STATUS) null else rows(emptyList())
        }
    }

    // ------------------------------------------------------------------ the paths

    /** Global search: live channels, Continue Watching, add-on results, then the Calendar. */
    private suspend fun suggest(query: String, limit: Int, signal: CancellationSignal?): List<AssistantRow> = coroutineScope {
        val s = settings()
        val share = (limit / 4).coerceAtLeast(3)
        val liveRows = async { if (s.liveTv) live(query, null, false, null, null, share, signal) else emptyList() }
        val continueRows = async { if (s.continueWatching) continueWatching(query, share, signal) else emptyList() }
        val calendarRows = async {
            if (!s.calendar) emptyList() else {
                val now = System.currentTimeMillis()
                calendar(now - 12 * HOUR_MS, now + 7 * DAY_MS, query, share, signal)
            }
        }
        val catalogRows = async { if (s.addons) catalog(query, null, s.homeCatalogsOnly, limit, signal) else emptyList() }
        val first = liveRows.await() + continueRows.await()
        val last = calendarRows.await()
        // Add-on results fill what live, Continue Watching and the Calendar leave of the limit.
        val middle = catalogRows.await().take((limit - first.size - last.size).coerceAtLeast(0))
        (first + middle + last).take(limit)
    }

    private suspend fun live(
        query: String?,
        group: String?,
        nowOnly: Boolean,
        fromMs: Long?,
        toMs: Long?,
        limit: Int,
        signal: CancellationSignal?
    ): List<AssistantRow> {
        // Rows arrive one by one: whatever is ready when the wait ends is returned.
        val sink = Collections.synchronizedList(ArrayList<AssistantRow>())
        bounded(LOCAL_TIMEOUT_MS, signal) { sources().live(query, group, nowOnly, fromMs, toMs, limit, sink) }
        return synchronized(sink) { sink.toList() }
    }

    private suspend fun continueWatching(query: String?, limit: Int, signal: CancellationSignal?): List<AssistantRow> =
        bounded(LOCAL_TIMEOUT_MS, signal) { sources().continueWatching(query, limit) }.orEmpty()

    private suspend fun calendar(from: Long, to: Long, query: String?, limit: Int, signal: CancellationSignal?): List<AssistantRow> =
        bounded(LOCAL_TIMEOUT_MS, signal) { sources().calendar(from, to, query, limit) }.orEmpty()

    /** Every add-on is asked at once; what answered within [ADDON_TIMEOUT_MS] is returned. */
    private suspend fun catalog(query: String, type: String?, homeOnly: Boolean, limit: Int, signal: CancellationSignal?): List<AssistantRow> =
        bounded(ADDON_TIMEOUT_MS + ADDON_GRACE_MS, signal) {
            sources().catalog(query, type, homeOnly, limit, ADDON_TIMEOUT_MS)
        }.orEmpty()

    private suspend fun status(): Cursor = coroutineScope {
        val s = settings()
        val addonCount = async { bounded(LOCAL_TIMEOUT_MS) { sources().addonCount() } ?: 0 }
        val channelCount = async { bounded(LOCAL_TIMEOUT_MS) { sources().visibleChannelCount() } ?: 0 }
        MatrixCursor(C.STATUS_COLUMNS, 1).apply {
            addRow(
                arrayOf<Any?>(
                    s.addons.bit(),
                    s.liveTv.bit(),
                    s.calendar.bit(),
                    s.continueWatching.bit(),
                    s.homeCatalogsOnly.bit(),
                    addonCount.await(),
                    channelCount.await()
                )
            )
        }
    }

    /** The Assistant switches. Unreadable (never expected): every source off, rather than ignoring a switch. */
    private suspend fun settings(): AssistantSettings =
        bounded(LOCAL_TIMEOUT_MS) { sources().settings() }
            ?: AssistantSettings(addons = false, homeCatalogsOnly = true, liveTv = false, calendar = false, continueWatching = false)

    /**
     * Runs [block] away from the query and waits at most [timeoutMs] for it. A block still busy
     * (a blocking guide read, say) is cancelled and left to wind down on its own.
     */
    private suspend fun <T> bounded(timeoutMs: Long, signal: CancellationSignal? = null, block: suspend () -> T): T? {
        if (signal?.isCanceled == true) return null
        val work = workScope.async { block() }
        signal?.setOnCancelListener { work.cancel() }
        return try {
            withTimeoutOrNull(timeoutMs) { work.await() }
        } catch (e: Exception) {
            if (e is CancellationException && !currentCoroutineContext().isActive) throw e
            Log.w(TAG, "Assistant search source failed", e)
            null
        } finally {
            signal?.setOnCancelListener(null)
            if (!work.isCompleted) work.cancel()
        }
    }

    private fun rows(list: List<AssistantRow>): Cursor {
        val cursor = MatrixCursor(C.COLUMNS, list.size)
        list.forEachIndexed { index, r ->
            cursor.addRow(
                arrayOf<Any?>(
                    index.toLong() + 1,
                    r.title,
                    r.subtitle,
                    r.image,
                    Intent.ACTION_VIEW,
                    r.data,
                    r.contentType,
                    if (r.isLive) 1 else 0,
                    r.year,
                    r.durationMs,
                    null,
                    r.kind,
                    r.intentUri,
                    r.backdrop,
                    r.logo,
                    r.channelNumber,
                    r.group,
                    r.nowTitle,
                    r.nowEndMs,
                    r.progress,
                    r.airMs,
                    r.source,
                    r.rating,
                    r.genres,
                    r.overview,
                    r.nowStartMs,
                    r.mediaType
                )
            )
        }
        return cursor
    }

    private fun Boolean.bit(): Int = if (this) 1 else 0

    override fun insert(uri: Uri, values: ContentValues?): Uri? =
        throw UnsupportedOperationException("Read-only")

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("Read-only")

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("Read-only")

    private companion object {
        const val TAG = "AssistantSearch"
        const val LOCAL_TIMEOUT_MS = 2_500L
        const val ADDON_TIMEOUT_MS = 3_800L
        /** Past the add-on wait, for gathering what came back. */
        const val ADDON_GRACE_MS = 350L
        const val HOUR_MS = 3_600_000L
        const val DAY_MS = 24 * HOUR_MS
    }
}
