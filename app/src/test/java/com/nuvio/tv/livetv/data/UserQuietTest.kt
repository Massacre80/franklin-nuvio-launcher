package com.nuvio.tv.livetv.data

import android.os.SystemClock
import com.nuvio.tv.livetv.home.LiveTvHomeFocus
import java.time.Duration
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class UserQuietTest {
    @After fun reset() { LiveTvHomeFocus.lastKeyAt = 0L; BackgroundWork.heavyJobs.value = 0 }

    @Test fun `coming back to the app counts as using it, until left alone`() {
        ShadowSystemClock.advanceBy(Duration.ofMinutes(5))
        LiveTvHomeFocus.lastKeyAt = 1L // the last press was long ago; Home isn't seen by the app
        BackgroundWork.cameToFront()
        assertEquals(20_000L, BackgroundWork.userQuietLeft(20_000L))
        ShadowSystemClock.advanceBy(Duration.ofSeconds(15))
        assertEquals(5_000L, BackgroundWork.userQuietLeft(20_000L))
        LiveTvHomeFocus.lastKeyAt = SystemClock.uptimeMillis() // a press starts the wait again
        assertEquals(20_000L, BackgroundWork.userQuietLeft(20_000L))
        ShadowSystemClock.advanceBy(Duration.ofSeconds(20))
        assertEquals(0L, BackgroundWork.userQuietLeft(20_000L))
    }

    @Test fun `an idle TV is not waited for`() = runBlocking {
        ShadowSystemClock.advanceBy(Duration.ofMinutes(10))
        LiveTvHomeFocus.lastKeyAt = 1L
        val t0 = System.nanoTime()
        BackgroundWork.awaitUserQuiet(20_000L, 60_000L)
        assertTrue((System.nanoTime() - t0) / 1_000_000 < 5_000)
    }
}
