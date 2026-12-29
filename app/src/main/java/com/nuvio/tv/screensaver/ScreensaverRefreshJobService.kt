package com.nuvio.tv.screensaver

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.os.Process
import android.util.Log
import com.nuvio.tv.core.util.scheduleSafely
import com.nuvio.tv.livetv.data.BackgroundWork
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Process-wide coordination between [ArtDreamService] and [ScreensaverRefreshJobService] so only
 * one TFLite interpreter / artwork ingestion runs at a time on low-RAM TV hardware.
 */
internal object ScreensaverIngestCoordinator {
    val mutex = Mutex()
    val dreamActive = AtomicBoolean(false)

    fun isMediaPlaying(context: Context): Boolean {
        val audio = context.getSystemService(AudioManager::class.java)
        return BackgroundWork.nuvioPlaying.value || audio?.isMusicActive == true
    }
}

/**
 * Periodic (12-hour) and watch-history-triggered background job that refreshes the screensaver's
 * popular catalogue and pre-ingests high-res layers + U²-Net cutouts for the user's Continue
 * Watching, Recently Watched, Calendar, and top taste-matched popular titles.
 *
 * Zero-jank guarantees:
 * - Single `THREAD_PRIORITY_BACKGROUND` thread with 2 TFLite threads (leaves cores free for TV UI).
 * - Immediately pauses / yields whenever media is playing or [ArtDreamService] becomes active.
 * - Serializes native TFLite teardown on the same ingest thread so `Interpreter.close()` can never
 *   race with an in-flight inference.
 */
class ScreensaverRefreshJobService : JobService() {

    private var jobScope: CoroutineScope? = null
    @Volatile private var activeCutter: SubjectCutter? = null
    private val stopped = AtomicBoolean(false)

    override fun onStartJob(params: JobParameters): Boolean {
        stopped.set(false)
        val appContext = applicationContext
        if (ScreensaverIngestCoordinator.isMediaPlaying(appContext) ||
            ScreensaverIngestCoordinator.dreamActive.get()
        ) {
            Log.d(TAG, "Deferring screensaver refresh (media playing or dream active)")
            jobFinished(params, /* wantsReschedule = */ true)
            return false
        }

        val entry = EntryPointAccessors.fromApplication(appContext, ScreensaverEntryPoint::class.java)
        val sources = ScreensaverSources(appContext, entry)
        val store = ArtLayerStore(appContext, entry.screensaverHttp())
        val executor = Executors.newSingleThreadExecutor { r ->
            Thread({
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                r.run()
            }, "screensaver-bg-refresh")
        }
        val dispatcher = executor.asCoroutineDispatcher()
        val cutter = SubjectCutter(appContext, threads = 2).also { activeCutter = it }

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO).also { jobScope = it }
        scope.launch {
            var needsReschedule = false
            try {
                if (!ScreensaverIngestCoordinator.mutex.tryLock()) {
                    Log.d(TAG, "Skipping refresh: another ingest is already running")
                    needsReschedule = true
                    return@launch
                }
                try {
                    val pool = withContext(dispatcher) { sources.pool(allowNetwork = true) }
                    val protectedKeys = pool.asSequence()
                        .filter { it.source.isPersonal }
                        .map { it.key }
                        .toSet()

                    var prepared = 0
                    for (item in pool) {
                        if (stopped.get() || prepared >= MAX_ITEMS_PER_RUN) break
                        if (ScreensaverIngestCoordinator.dreamActive.get()) break
                        if (ScreensaverIngestCoordinator.isMediaPlaying(appContext)) {
                            needsReschedule = true
                            break
                        }
                        if (item.source == ArtSource.PACK || item.imageUrl == null) continue
                        if (store.isReady(item) && !store.needsCutout(item)) continue

                        // Preparing one title keeps a core busy for several seconds (measured on
                        // franklin: this thread took 37 s of CPU and 13 collections during 45 s
                        // of browsing Home). Wait until the remote has been quiet for a while.
                        while (!stopped.get() && !ScreensaverIngestCoordinator.dreamActive.get() &&
                            // The start counts as a key press: nothing may run while the launcher is still loading.
                            android.os.SystemClock.uptimeMillis() - maxOf(
                                com.nuvio.tv.livetv.home.LiveTvHomeFocus.lastKeyAt, Process.getStartUptimeMillis(),
                            ) < USER_QUIET_MS
                        ) delay(USER_QUIET_POLL_MS)
                        if (stopped.get() || ScreensaverIngestCoordinator.dreamActive.get()) break

                        val ok = withContext(dispatcher) {
                            if (stopped.get()) false
                            else runCatching { store.ingest(item, cutter, protectedKeys) }
                                .onFailure { Log.w(TAG, "bg ingest ${item.title}", it) }
                                .getOrDefault(false)
                        }
                        if (ok) prepared++
                        if (prepared < MAX_ITEMS_PER_RUN && !stopped.get()) delay(ITEM_GAP_MS)
                    }
                    Log.i(TAG, "Background refresh finished: prepared=$prepared pool=${pool.size}")
                } finally {
                    ScreensaverIngestCoordinator.mutex.unlock()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "Background screensaver refresh failed", t)
            } finally {
                cutter.cancel()
                executor.execute { cutter.close() }
                executor.shutdown()
                if (activeCutter === cutter) activeCutter = null
                jobFinished(params, needsReschedule)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        stopped.set(true)
        activeCutter?.cancel()
        jobScope?.cancel()
        jobScope = null
        return true
    }

    companion object {
        private const val TAG = "ScreensaverRefreshJob"
        private const val JOB_ID_PERIODIC = 10_020
        private const val JOB_ID_IMMEDIATE = 10_021
        private const val PERIODIC_INTERVAL_MS = 12L * 60 * 60 * 1000L
        private const val PERIODIC_FLEX_MS = 60L * 60 * 1000L
        private const val IMMEDIATE_MIN_LATENCY_MS = 30_000L
        // At least 15 minutes after the latest start delay, or Android ignores the network condition.
        private const val IMMEDIATE_DEADLINE_MS = 30L * 60 * 1000L
        private const val MAX_ITEMS_PER_RUN = 6
        private const val ITEM_GAP_MS = 1_500L
        /** No key press for this long before a title is prepared: the user is not browsing. */
        private const val USER_QUIET_MS = 120_000L
        private const val USER_QUIET_POLL_MS = 3_000L

        /** Ensures the persisted 12-hour refresh job is scheduled without resetting an existing timer. */
        fun ensurePeriodicScheduled(context: Context) {
            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            if (scheduler.getPendingJob(JOB_ID_PERIODIC) != null) return
            val job = JobInfo.Builder(
                JOB_ID_PERIODIC,
                ComponentName(context, ScreensaverRefreshJobService::class.java),
            )
                .setPeriodic(PERIODIC_INTERVAL_MS, PERIODIC_FLEX_MS)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build()
            if (scheduler.scheduleSafely(job)) {
                Log.i(TAG, "Scheduled 12-hour periodic screensaver refresh")
            }
        }

        /** Schedules a deferred one-shot refresh (e.g. after watch history changes or stale cache). */
        fun scheduleDeferredRefresh(context: Context, minLatencyMs: Long = IMMEDIATE_MIN_LATENCY_MS) {
            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            val job = JobInfo.Builder(
                JOB_ID_IMMEDIATE,
                ComponentName(context, ScreensaverRefreshJobService::class.java),
            )
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setMinimumLatency(minLatencyMs)
                .setOverrideDeadline(IMMEDIATE_DEADLINE_MS)
                .build()
            if (scheduler.scheduleSafely(job)) {
                Log.d(TAG, "Scheduled deferred screensaver refresh (minLatency=${minLatencyMs}ms)")
            }
        }
    }
}

/**
 * Started once from [com.nuvio.tv.NuvioApplication.onCreate]: ensures the 12-hour periodic refresh
 * job is registered, triggers a gentle post-boot catch-up if the cache is stale, and debounces
 * watch-history updates so newly watched / paused titles are pre-prepared before the TV dreams.
 */
internal object ScreensaverRefreshBootstrap {
    private val started = AtomicBoolean(false)

    @OptIn(kotlinx.coroutines.FlowPreview::class)
    fun start(context: Context) {
        if (!started.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        ScreensaverRefreshJobService.ensurePeriodicScheduled(appContext)

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch {
            val entry = EntryPointAccessors.fromApplication(appContext, ScreensaverEntryPoint::class.java)
            val sources = ScreensaverSources(appContext, entry)
            val store = ArtLayerStore(appContext, entry.screensaverHttp())

            // Catch up quietly 45s after boot if popular.json is >12h old or personal art isn't cached yet.
            val personalMissing = runCatching {
                sources.pool(allowNetwork = false)
                    .any { it.source.isPersonal && (!store.isReady(it) || store.needsCutout(it)) }
            }.getOrDefault(false)
            if (sources.isPopularStale() || personalMissing) {
                ScreensaverRefreshJobService.scheduleDeferredRefresh(appContext, minLatencyMs = 45_000L)
            }

            // Whenever Continue Watching updates, pre-prepare its artwork 60s later (while idle).
            launch {
                entry.screensaverContinueWatching().snapshotVersion
                    .drop(1)
                    .debounce(60_000L)
                    .collect {
                        ScreensaverRefreshJobService.scheduleDeferredRefresh(appContext, minLatencyMs = 30_000L)
                    }
            }
            // Whenever WatchProgress updates (including newly completed movies/episodes), pre-prepare too.
            launch {
                entry.screensaverWatchProgress().allProgress
                    .drop(1)
                    .debounce(60_000L)
                    .collect {
                        ScreensaverRefreshJobService.scheduleDeferredRefresh(appContext, minLatencyMs = 30_000L)
                    }
            }
            // Whenever items are marked watched (locally or via Trakt/Simkl sync), pre-prepare too.
            launch {
                entry.screensaverWatchedItems().allItems
                    .drop(1)
                    .debounce(60_000L)
                    .collect {
                        ScreensaverRefreshJobService.scheduleDeferredRefresh(appContext, minLatencyMs = 30_000L)
                    }
            }
        }
    }
}
