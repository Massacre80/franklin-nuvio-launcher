package com.nuvio.tv.core.profile

import org.junit.Assert.assertEquals
import org.junit.Test

class PinLockoutTest {
    @Test
    fun `wrong pins wait longer the more there are`() {
        assertEquals(listOf(0, 0, 30, 60, 300, 300), listOf(1, 4, 5, 10, 15, Int.MAX_VALUE).map(::pinLockoutSeconds))
    }
}
