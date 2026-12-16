package com.nuvio.tv.screensaver

import android.content.Context
import android.os.Process
import android.util.Log
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Runs one dream: which art is on screen (one artwork's two layers at a time; the change dips
 * through black so the old layers are freed before the new ones are decoded), the scoreboard while
 * a followed game is live, the minute tick, and the background work that prepares more art. All of
 * it stops in [stop] (onDreamingStopped); nothing here runs while the TV is in use.
 */
internal class ScreensaverController(private val context: Context, private val scope: CoroutineScope) {
    private val entry = EntryPointAccessors.fromApplication(context.applicationContext, ScreensaverEntryPoint::class.java)
    val sources = ScreensaverSources(context, entry)

    // One low-priority thread for downloads, decoding, the model and encoding.
    private val ingestExecutor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            r.run()
        }, "screensaver-ingest")
    }
    private val ingestDispatcher = ingestExecutor.asCoroutineDispatcher()
    private val store = ArtLayerStore(context, entry.screensaverHttp())
    private val cutter = SubjectCutter(context, threads = 2)
    private val stateFile = File(context.cacheDir, "screensaver/state.json")

    private val _art = MutableStateFlow<ArtLayers?>(null)
    val art: StateFlow<ArtLayers?> = _art
    private val _scoreboard = MutableStateFlow(false)
    val scoreboard: StateFlow<Boolean> = _scoreboard
    /** True while the screen is dipped to black between two pieces of art. */
    private val _veil = MutableStateFlow(true)
    val veil: StateFlow<Boolean> = _veil
    private val _now = MutableStateFlow(System.currentTimeMillis())
    val now: StateFlow<Long> = _now
    /** Burn-in drift: one step per minute (see [driftOffset]). */
    private val _drift = MutableStateFlow(0)
    val drift: StateFlow<Int> = _drift
    private val _ctx = MutableStateFlow(ScreensaverContext())
    val ctx: StateFlow<ScreensaverContext> = _ctx

    private val jobs = ArrayList<Job>()
    /** D-pad Right while dreaming: end the current slot now (next artwork). */
    private val skipSignal = Channel<Unit>(Channel.CONFLATED)

    fun skip() {
        skipSignal.trySend(Unit)
    }

    /** Waits out one slot, or less when [skip] is called. */
    private suspend fun slot(ms: Long) {
        withTimeoutOrNull(ms) { skipSignal.receive() }
    }

    @Volatile private var pool: List<ArtItem> = emptyList()
    private var personalIndex = 0
    private var popularIndex = 0
    private var packIndex = 0
    private var rotationStep = 0
    private var lastShownKey: String? = null
    /** The layout of the art shown last, so the next one looks different (ArtPlanner.choose). */
    private var lastPlan: ArtPlan? = null
    @Volatile private var stopped = false

    fun start() {
        stopped = false
        ScreensaverIngestCoordinator.dreamActive.set(true)
        sources.start()
        jobs += scope.launch { rotate() }
        jobs += scope.launch { keepContext() }
        jobs += scope.launch { prepareArt() }
    }

    /** ACTION_TIME_TICK: redraw the clock and move the overlays one drift step. */
    fun tick() {
        _now.value = System.currentTimeMillis()
        _drift.value = _drift.value + 1
    }

    private suspend fun rotate() {
        withContext(Dispatchers.IO) {
            restoreRotationState()
            pool = sources.pool(allowNetwork = false)
        }
        var slot = 0
        var poolAt = System.currentTimeMillis()
        while (scope.isActive) {
            val live = _ctx.value.live != null
            if (live && slot % 2 == 0) {
                change { _scoreboard.value = true }
                slot(LIVE_SLOT_MS)
            } else {
                val item = withContext(Dispatchers.IO) { nextItem() }
                change {
                    _scoreboard.value = false
                    _art.value = item?.let { withContext(Dispatchers.IO) { store.load(it, lastPlan) } }
                    _art.value?.let {
                        lastPlan = it.plan
                        lastShownKey = it.item.key
                        withContext(Dispatchers.IO) { saveRotationState() }
                    }
                    _ctx.value = sources.context(_art.value?.item)
                }
                slot(if (live) LIVE_SLOT_MS else ART_SLOT_MS)
            }
            slot++
            if (System.currentTimeMillis() - poolAt > POOL_REFRESH_MS) {
                pool = withContext(Dispatchers.IO) { sources.pool(allowNetwork = false) }
                poolAt = System.currentTimeMillis()
            }
        }
    }

    /**
     * Interleaves ready personal art (Continue Watching, Recently Watched, Calendar) with popular
     * art at a 2:1 ratio so what the user watches is front and centre without feeling repetitive.
     * Falls back to the built-in pack only when no real artwork is cached yet.
     */
    private fun nextItem(): ArtItem? {
        val snapshot = pool
        val personal = snapshot.filter { it.source.isPersonal && store.isReady(it) }
        val popular = snapshot.filter { it.source == ArtSource.POPULAR && store.isReady(it) }

        val pick: ArtItem? = when {
            personal.isNotEmpty() && popular.isNotEmpty() -> {
                val wantPersonal = (rotationStep++ % 3) != 2
                if (wantPersonal) pickAvoidRepeat(personal, isPersonal = true)
                else pickAvoidRepeat(popular, isPersonal = false)
            }
            personal.isNotEmpty() -> {
                rotationStep++
                pickAvoidRepeat(personal, isPersonal = true)
            }
            popular.isNotEmpty() -> {
                rotationStep++
                pickAvoidRepeat(popular, isPersonal = false)
            }
            else -> {
                val pack = snapshot.filter { it.source == ArtSource.PACK }
                if (pack.isEmpty()) null else pack[packIndex++ % pack.size]
            }
        }
        return pick
    }

    private fun pickAvoidRepeat(list: List<ArtItem>, isPersonal: Boolean): ArtItem {
        val idx = if (isPersonal) personalIndex++ else popularIndex++
        var candidate = list[Math.floorMod(idx, list.size)]
        if (list.size > 1 && candidate.key == lastShownKey) {
            val nextIdx = if (isPersonal) personalIndex++ else popularIndex++
            candidate = list[Math.floorMod(nextIdx, list.size)]
        }
        return candidate
    }

    private fun restoreRotationState() {
        val json = runCatching {
            if (stateFile.exists()) JSONObject(stateFile.readText()) else null
        }.getOrNull() ?: return
        personalIndex = json.optInt("personalIndex", 0).coerceAtLeast(0)
        popularIndex = json.optInt("popularIndex", 0).coerceAtLeast(0)
        rotationStep = json.optInt("rotationStep", 0).coerceAtLeast(0)
        lastShownKey = json.optString("lastShownKey").takeIf { it.isNotBlank() }
    }

    private fun saveRotationState() {
        runCatching {
            val json = JSONObject()
                .put("personalIndex", personalIndex)
                .put("popularIndex", popularIndex)
                .put("rotationStep", rotationStep)
                .put("lastShownKey", lastShownKey.orEmpty())
            ArtLayerStore.writeTextAtomically(stateFile, json.toString())
        }.onFailure { Log.w(TAG, "save rotation state", it) }
    }

    /** Dip to black, swap (freeing the old layers first), come back. */
    private suspend fun change(swap: suspend () -> Unit) {
        _veil.value = true
        delay(FADE_MS + 50L)
        val old = _art.value
        _art.value = null
        delay(80) // let a frame without the old bitmaps be drawn before they are freed
        old?.recycle()
        swap()
        delay(50)
        _veil.value = false
    }

    private suspend fun keepContext() {
        while (scope.isActive) {
            delay(CONTEXT_MS)
            _ctx.value = sources.context(_art.value?.item)
        }
    }

    /**
     * Prepares art while the TV dreams: refreshes personal + 12h popular metadata, then ingests
     * any missing/outdated items (personal Continue Watching + Recently Watched first) one at a
     * time on the background thread, serialized with [ScreensaverIngestCoordinator.mutex].
     */
    private suspend fun prepareArt() {
        delay(PREPARE_DELAY_MS)
        ScreensaverIngestCoordinator.mutex.withLock {
            if (!scope.isActive || stopped) return
            val updatedPool = withContext(ingestDispatcher) { sources.pool(allowNetwork = true) }
            pool = updatedPool
            val protectedKeys = updatedPool.asSequence()
                .filter { it.source.isPersonal }
                .map { it.key }
                .toSet()

            var done = 0
            for (item in updatedPool) {
                if (!scope.isActive || stopped || done >= PREPARE_PER_DREAM) break
                if (item.source == ArtSource.PACK || item.imageUrl == null) continue
                if (store.isReady(item) && !store.needsCutout(item)) continue
                while (ScreensaverIngestCoordinator.isMediaPlaying(context)) {
                    delay(30_000)
                }
                if (!scope.isActive || stopped) break
                val ok = withContext(ingestDispatcher) {
                    if (stopped) false
                    else runCatching { store.ingest(item, cutter, protectedKeys) }
                        .onFailure { Log.w(TAG, "prepare ${item.title}", it) }
                        .getOrDefault(false)
                }
                if (ok) {
                    done++
                    // Refresh pool snapshot so rotate() immediately sees newly ingested personal art.
                    pool = updatedPool
                }
                delay(PREPARE_GAP_MS)
            }
        }
    }

    fun stop() {
        stopped = true
        ScreensaverIngestCoordinator.dreamActive.set(false)
        // Signal TFLite cancellation immediately (non-blocking), cancel coroutines, then enqueue
        // native interpreter teardown strictly on ingestExecutor so it runs AFTER any in-flight
        // inference completes — preventing libtensorflowlite_jni SIGSEGV on wake-up.
        cutter.cancel()
        jobs.forEach { it.cancel() }
        jobs.clear()
        runCatching {
            ingestExecutor.execute { cutter.close() }
            ingestExecutor.shutdown()
        }
    }

    /** Called after the composition is gone: frees the last layers. */
    fun release() {
        _art.value?.recycle()
        _art.value = null
    }

    companion object {
        private const val TAG = "Screensaver"
        const val FADE_MS = 600
        private const val ART_SLOT_MS = 60_000L
        private const val LIVE_SLOT_MS = 120_000L
        private const val CONTEXT_MS = 30_000L
        private const val POOL_REFRESH_MS = 30 * 60_000L
        private const val PREPARE_DELAY_MS = 8_000L
        private const val PREPARE_GAP_MS = 3_000L
        private const val PREPARE_PER_DREAM = 8

        /** Lissajous drift, 1 dp per minute, within ±6 dp x / ±4 dp y (design 09). */
        fun driftOffset(step: Int): Pair<Int, Int> {
            val x = tri(step, 6)
            val y = tri(step * 2 / 3, 4)
            return x to y
        }

        private fun tri(step: Int, amp: Int): Int {
            val period = amp * 4
            val p = ((step % period) + period) % period
            return when {
                p < amp -> p
                p < 3 * amp -> 2 * amp - p
                else -> p - 4 * amp
            }
        }
    }
}
