package com.latkovsky.rezka

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogSectionsTest {
    @Test
    fun catalogStartsWithSectionChoicesInsteadOfContentCards() {
        assertEquals(listOf("films", "series", "cartoons", "anime", "doramas"), FoxCatalogSections.map { it.key })
        assertTrue(FoxCatalogSections.all { it.title.isNotBlank() && it.description.isNotBlank() })
    }
}
