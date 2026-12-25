package com.latkovsky.rezka

import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseVersionTest {
    @Test
    fun comparesNumericComponentsInsteadOfLexicographicStrings() {
        assertEquals(1, compareVersionNames("1.0.10", "1.0.9"))
        assertEquals(-1, compareVersionNames("1.0.9", "1.0.10"))
        assertEquals(1, compareVersionNames("1.0.15", "1.0.11"))
        assertEquals(0, compareVersionNames("v1.0.10", "1.0.10"))
    }

    @Test
    fun treatsMissingTrailingComponentsAsZero() {
        assertEquals(0, compareVersionNames("1.2", "1.2.0"))
        assertEquals(1, compareVersionNames("1.2.1", "1.2"))
    }
}
