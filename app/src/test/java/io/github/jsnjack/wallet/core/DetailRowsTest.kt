package io.github.jsnjack.wallet.core

import org.junit.Assert.assertEquals
import org.junit.Test

class DetailRowsTest {
    @Test
    fun shortValuesShareARowOfFourColumns() {
        assertEquals(listOf(listOf(100, 100, 100, 100), listOf(100)), DetailRows.pack(listOf(20, 90, 100, 5, 40), 400))
    }

    @Test
    fun longValuesTakeTheRoomTheyNeed() {
        // A long name on a row of its own, then three that fit together.
        assertEquals(listOf(listOf(390), listOf(100, 160, 110)), DetailRows.pack(listOf(390, 80, 160, 110), 400))
        // Wider than the row: all of it, and the text wraps.
        assertEquals(listOf(listOf(100), listOf(400), listOf(100)), DetailRows.pack(listOf(50, 900, 50), 400))
    }

    @Test
    fun noValuesGiveNoRows() = assertEquals(emptyList<List<Int>>(), DetailRows.pack(emptyList(), 400))
}
