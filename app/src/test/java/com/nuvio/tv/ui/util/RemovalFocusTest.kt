package com.nuvio.tv.ui.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RemovalFocusTest {
    @Test
    fun `waits while the item is still listed`() {
        assertNull(removalFocusTarget(PendingRemovalFocus("b", 1), listOf("a", "b", "c")))
    }

    @Test
    fun `takes the item that moved into its place`() {
        assertEquals(1, removalFocusTarget(PendingRemovalFocus("b", 1), listOf("a", "c")))
    }

    @Test
    fun `takes the new last item when the last one goes`() {
        assertEquals(1, removalFocusTarget(PendingRemovalFocus("c", 2), listOf("a", "b")))
    }

    @Test
    fun `has nowhere to go in an empty list`() {
        assertNull(removalFocusTarget(PendingRemovalFocus("a", 0), emptyList()))
    }
}
