package com.nuvio.tv.screensaver

import android.content.Context
import android.os.Process
import android.util.Log
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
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

    private val _stage = MutableStateFlow(Stage(Scene(0, SceneKind.BLANK, null, 0), null))
    /** What is on screen: one scene, or two while the new one fades in over the old one. */
    val stage: StateFlow<Stage> = _stage
    private var sceneId = 0
    /** True once the dream is waking: the screen fades to black before it goes. */
    private val _veil = MutableStateFlow(false)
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
    private var packIndex = 0
    private var rotationStep = 0
    /**
     * When each artwork was last on screen, as a count of showings ([seq]). The next one is always
     * the one shown longest ago, so nothing comes round again until the others have had a turn,
     * however the list changes between picks (new art prepared, Continue Watching reordered).
     */
    private val shown = HashMap<String, Long>()
    private var seq = 0L
    /** The layout of the art shown last, so the next one looks different (ArtPlanner.choose). */
    private var lastPlan: ArtPlan? = null
    @Volatile private var stopped = false
    /** With several followed games live: whose turn it is on the note and on the scoreboard. */
    private var noteTurn = 0
    private var boardTurn = 0

    fun start() {
        stopped = false
        ScreensaverIngestCoordinator.dreamActive.set(true)
        sources.start()
        jobs += scope.launch { rotate() }
        jobs += scope.launch { keepContext() }
        jobs += scope.launch { followScores() }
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
        // Known before the first slot, so a game that is already on opens the dream.
        _ctx.value = sources.context(null, noteTurn, boardTurn)
        var scoreNext = true
        var poolAt = System.currentTimeMillis()
        while (scope.isActive) {
            val live = _ctx.value.live != null
            if (live && scoreNext) {
                scoreNext = false
                boardTurn++
                change(Scene(++sceneId, SceneKind.SCORE, null, SCORE_FADE_MS), sources.context(null, noteTurn, boardTurn))
                slot(LIVE_SLOT_MS)
            } else {
                scoreNext = true
                // Decoded while the current art is still up, so the change never waits on it.
                val next = withContext(Dispatchers.IO + NonCancellable) { loadNext() }
                if (!scope.isActive || stopped) {
                    next?.recycle()
                    break
                }
                next?.let { lastPlan = it.plan }
                val notes = sources.context(next?.item, noteTurn, boardTurn)
                val first = _stage.value.current.kind == SceneKind.BLANK
                change(Scene(++sceneId, if (next != null) SceneKind.ART else SceneKind.CLOCK, next, if (first) FIRST_FADE_MS else ART_FADE_MS), notes)
                slot(if (live) LIVE_SLOT_MS else ART_SLOT_MS)
            }
            if (System.currentTimeMillis() - poolAt > POOL_REFRESH_MS) {
                pool = withContext(Dispatchers.IO) { sources.pool(allowNetwork = false) }
                poolAt = System.currentTimeMillis()
            }
        }
    }

    /**
     * The next artwork, decoded. One that fails to load (file gone, out of memory) is passed over
     * for the one after it, so a bad file never leaves the bare clock up for a whole slot.
     */
    private fun loadNext(): ArtLayers? {
        repeat(LOAD_TRIES) {
            val item = nextItem() ?: return null
            shown[item.key] = ++seq
            val layers = runCatching { store.load(item, lastPlan) }
                .onFailure { Log.w(TAG, "load ${item.title}", it) }
                .getOrNull()
            if (layers != null) {
                saveRotationState()
                return layers
            }
        }
        saveRotationState()
        return null
    }

    /**
     * Ready personal art (Continue Watching, Recently Watched, Calendar) and popular art, two
     * personal to one popular, each time taking the one shown longest ago (never shown first, in
     * the list's own order: the most recently watched). When one kind has too few to keep
     * [MIN_GAP] other artworks between two showings of the same one, the other kind fills in.
     * The built-in pack only when no real artwork is prepared yet.
     */
    private fun nextItem(): ArtItem? {
        val snapshot = pool
        val ready = snapshot.filter { it.source != ArtSource.PACK && store.isReady(it) }
        if (ready.isEmpty()) {
            val pack = snapshot.filter { it.source == ArtSource.PACK }
            return if (pack.isEmpty()) null else pack[packIndex++ % pack.size]
        }
        val personal = ready.filter { it.source.isPersonal }
        val popular = ready.filter { !it.source.isPersonal }
        val wantPersonal = when {
            personal.isEmpty() -> false
            popular.isEmpty() -> true
            else -> rotationStep % 3 != 2
        }
        rotationStep = (rotationStep + 1) % 3
        fun oldest(list: List<ArtItem>): ArtItem? = list.minByOrNull { shown[it.key] ?: 0L }
        val gap = minOf(ready.size - 1, MIN_GAP)
        fun rested(item: ArtItem?): Boolean = item != null && (shown[item.key]?.let { seq - it >= gap } ?: true)
        val first = oldest(if (wantPersonal) personal else popular)
        val second = oldest(if (wantPersonal) popular else personal)
        return when {
            rested(first) -> first
            rested(second) -> second
            else -> listOfNotNull(first, second).minByOrNull { shown[it.key] ?: 0L }
        }
    }

    private fun restoreRotationState() {
        val json = runCatching {
            if (stateFile.exists()) JSONObject(stateFile.readText()) else null
        }.getOrNull() ?: return
        rotationStep = Math.floorMod(json.optInt("rotationStep", 0), 3)
        seq = json.optLong("seq", 0L).coerceAtLeast(0L)
        shown.clear()
        json.optJSONObject("shown")?.let { o ->
            o.keys().forEach { k -> shown[k] = o.optLong(k, 0L) }
        }
    }

    private fun saveRotationState() {
        runCatching {
            // Only art still in the list is remembered.
            val keep = pool.mapTo(HashSet()) { it.key }
            shown.keys.retainAll(keep)
            val map = JSONObject()
            shown.forEach { (k, v) -> map.put(k, v) }
            val json = JSONObject()
                .put("rotationStep", rotationStep)
                .put("seq", seq)
                .put("shown", map)
            ArtLayerStore.writeTextAtomically(stateFile, json.toString())
        }.onFailure { Log.w(TAG, "save rotation state", it) }
    }

    /**
     * Brings [next] in over what is showing: for the length of its fade both are on screen (the
     * old one fully drawn underneath, so nothing dark ever shows between them), then the old one
     * is dropped and its bitmaps freed a frame later.
     */
    private suspend fun change(next: Scene, notes: ScreensaverContext) {
        val old = _stage.value.current
        // Stage first: the old scene is marked leaving (and holds its notes) before the new
        // notes arrive, so they only ever show on the scene they belong to.
        _stage.value = Stage(next, old)
        _ctx.value = notes
        // Until the fade has really ended on screen (a late first frame starts it late); the
        // timeout only covers a screen that is not drawing at all.
        withTimeoutOrNull(next.fadeMs + 2_000L) { next.shown.await() }
        _stage.value = Stage(next, null)
        // Not cancellable: from here the old scene is off the stage, so nothing else frees it.
        withContext(NonCancellable) {
            delay(80) // let a frame without the old bitmaps be drawn before they are freed
            old.art?.recycle()
        }
    }

    /** The dream is waking: a short fade to black first (see ArtDreamService.onWakeUp). */
    fun fadeOut() {
        _veil.value = true
    }

    private fun refreshContext() {
        _ctx.value = sources.context(_stage.value.current.art?.item, noteTurn, boardTurn)
        // The game ended while its scoreboard was up: move on now, not at the end of the slot.
        if (_stage.value.current.kind == SceneKind.SCORE && _ctx.value.live == null) skip()
    }

    /** Every 30 s (20 s with several games live, each taking its turn on the note). */
    private suspend fun keepContext() {
        while (scope.isActive) {
            val several = _ctx.value.left?.live == true && sources.liveCount > 1
            delay(if (several) NOTE_TURN_MS else CONTEXT_MS)
            if (several) noteTurn++
            withContext(Dispatchers.Default) { refreshContext() }
        }
    }

    /** A new score from the feed is drawn as soon as it arrives, not at the next half minute. */
    @OptIn(kotlinx.coroutines.FlowPreview::class)
    private suspend fun followScores() {
        sources.sportsChanges().drop(1).debounce(400).collect {
            withContext(Dispatchers.Default) { refreshContext() }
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
        sources.stop()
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
        val st = _stage.value
        _stage.value = Stage(Scene(++sceneId, SceneKind.BLANK, null, 0), null)
        st.current.art?.recycle()
        st.leaving?.art?.recycle()
    }

    companion object {
        private const val TAG = "Screensaver"
        /** One picture into the next. */
        const val ART_FADE_MS = 900
        /** Into and out of the scoreboard, and the first picture from black. */
        const val SCORE_FADE_MS = 600
        const val FIRST_FADE_MS = 600
        /** To black as the dream wakes. */
        const val WAKE_FADE_MS = 150
        private const val NOTE_TURN_MS = 20_000L
        private const val ART_SLOT_MS = 60_000L
        private const val LIVE_SLOT_MS = 120_000L
        private const val CONTEXT_MS = 30_000L
        private const val POOL_REFRESH_MS = 30 * 60_000L
        private const val PREPARE_DELAY_MS = 8_000L
        private const val PREPARE_GAP_MS = 3_000L
        private const val PREPARE_PER_DREAM = 8
        /** Other artworks shown between two showings of the same one, when there are that many. */
        private const val MIN_GAP = 4
        private const val LOAD_TRIES = 3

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
