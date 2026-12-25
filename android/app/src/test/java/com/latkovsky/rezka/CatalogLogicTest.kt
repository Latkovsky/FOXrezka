package com.latkovsky.rezka

import com.latkovsky.rezka.core.Card
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogLogicTest {
    private fun card(path: String) = Card(
        id = path,
        title = path,
        path = path,
        poster = "",
        info = "",
        kind = "films",
    )

    @Test
    fun pageMergeKeepsOrderAndRemovesCrossPageDuplicates() {
        val result = mergeCatalogPage(
            current = listOf(card("/a"), card("/b")),
            incoming = listOf(card("/b"), card("/c"), card("/d")),
        )

        assertEquals(listOf("/a", "/b", "/c", "/d"), result.cards.map { it.path })
        assertEquals(2, result.addedCount)
        assertTrue(result.hasMore)
    }

    @Test
    fun emptyOrRepeatedPageStopsPagination() {
        val current = listOf(card("/a"), card("/b"))

        assertFalse(mergeCatalogPage(current, emptyList()).hasMore)
        assertFalse(mergeCatalogPage(current, listOf(card("/a"), card("/b"))).hasMore)
    }

    @Test
    fun emptyFilteredPageCanAdvanceWhenTheSourceHasAnotherPage() {
        val result = mergeCatalogPage(emptyList(), emptyList(), sourceHasMore = true)
        assertTrue(result.cards.isEmpty())
        assertTrue(result.hasMore)
    }
}
