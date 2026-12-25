package com.latkovsky.rezka

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchHistoryTest {
    @Test
    fun historyMovesRepeatedQueryToTopAndDeduplicatesCaseInsensitively() {
        val result = updateSearchHistory(listOf("Matrix", "Дом Дракона"), "  matrix  ")
        assertEquals(listOf("matrix", "Дом Дракона"), result)
    }

    @Test
    fun blankQueryDoesNotChangeHistory() {
        val current = listOf("Matrix", "Thrones")
        assertEquals(current, updateSearchHistory(current, "   "))
    }

    @Test
    fun historyIsLimitedToTwelveEntries() {
        val current = (1..20).map { "query$it" }
        val result = updateSearchHistory(current, "fresh")
        assertEquals(12, result.size)
        assertEquals("fresh", result.first())
        assertEquals("query11", result.last())
    }
}
