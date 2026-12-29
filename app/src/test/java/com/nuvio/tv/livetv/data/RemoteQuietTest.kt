package com.nuvio.tv.livetv.data

import org.junit.Assert.assertEquals
import org.junit.Test

class RemoteQuietTest {
    @Test fun noPressYetIsQuiet() = assertEquals(0L, BackgroundWork.remoteQuietLeft(5_000, 0, 150))
    @Test fun waitsOutTheRest() = assertEquals(100L, BackgroundWork.remoteQuietLeft(5_050, 5_000, 150))
    @Test fun quietLongEnough() = assertEquals(0L, BackgroundWork.remoteQuietLeft(5_150, 5_000, 150))
    @Test fun neverLongerThanAsked() = assertEquals(150L, BackgroundWork.remoteQuietLeft(4_000, 5_000, 150))
}
