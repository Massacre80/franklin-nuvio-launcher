package com.nuvio.tv.screensaver

import android.content.Context
import android.media.AudioManager
import android.os.Process
import android.util.Log
import com.nuvio.tv.livetv.data.BackgroundWork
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
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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
    private val cutter = SubjectCutter(context, ingestExecutor)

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
    private var artIndex = 0
    /** The layout of the art shown last, so the next one looks different (ArtAnalyzer.choose). */
    private var lastPlan: ArtPlan? = null

    fun start() {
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
        pool = withContext(Dispatchers.IO) { sources.pool(allowNetwork = false) }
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
                    _art.value?.let { lastPlan = it.plan }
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

    /** Personal and popular art that is ready; the built-in pack only when there is none. */
    private fun nextItem(): ArtItem? {
        val ready = pool.filter { it.source != ArtSource.PACK && store.isReady(it) }
        val list = ready.ifEmpty { pool.filter { it.source == ArtSource.PACK } }
        if (list.isEmpty()) return null
        return list[artIndex++ % list.size]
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
     * Prepares art while the TV dreams: after [PREPARE_DELAY_MS], one artwork at a time on the
     * background thread (download the high-res background, make the display-size frame, cut the
     * subject out), at most [PREPARE_PER_DREAM] per dream, paused while anything plays.
     */
    private suspend fun prepareArt() {
        delay(PREPARE_DELAY_MS)
        pool = withContext(ingestDispatcher) { sources.pool(allowNetwork = true) }
        var done = 0
        for (item in pool) {
            if (!scope.isActive || done >= PREPARE_PER_DREAM) break
            if (item.source == ArtSource.PACK || item.imageUrl == null) continue
            if (store.isReady(item) && !store.needsCutout(item)) continue
            while (playing()) delay(30_000)
            val ok = withContext(ingestDispatcher) {
                runCatching { store.ingest(item, cutter) }.onFailure { Log.w(TAG, "prepare ${item.title}", it) }.getOrDefault(false)
            }
            if (ok) done++
            delay(PREPARE_GAP_MS)
        }
    }

    private fun playing(): Boolean {
        val audio = context.getSystemService(AudioManager::class.java)
        return BackgroundWork.nuvioPlaying.value || audio?.isMusicActive == true
    }

    fun stop() {
        jobs.forEach { it.cancel() }
        jobs.clear()
        cutter.close()
        ingestExecutor.shutdownNow()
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
        private const val PREPARE_DELAY_MS = 20_000L
        private const val PREPARE_GAP_MS = 4_000L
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
