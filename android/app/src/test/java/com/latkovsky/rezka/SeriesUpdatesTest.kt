package com.latkovsky.rezka

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeriesUpdatesTest {
    private fun item(
        latest: Int = 9,
        seen: Int = 9,
        path: String = "/series/example",
    ) = WatchListItem(
        path = path,
        title = "Example",
        poster = "",
        info = "",
        status = WatchStatus.WATCHING,
        latestEpisodeCount = latest,
        seenEpisodeCount = seen,
    )

    @Test
    fun firstCheckSetsBaselineWithoutShowingOldEpisodesAsNew() {
        val result = updateTrackedEpisodeCount(listOf(item(latest = 0, seen = 0)), "/series/example", 9)

        assertEquals(9, result.single().latestEpisodeCount)
        assertEquals(9, result.single().seenEpisodeCount)
        assertEquals(0, newEpisodeCount(result.single()))
    }

    @Test
    fun laterCheckCountsEpisodesAfterTheSeenBaseline() {
        val result = updateTrackedEpisodeCount(listOf(item()), "/series/example", 12)

        assertEquals(12, result.single().latestEpisodeCount)
        assertEquals(9, result.single().seenEpisodeCount)
        assertEquals(3, newEpisodeCount(result.single()))
    }

    @Test
    fun olderOrUnrelatedCountsDoNotCreateOrClearUpdates() {
        val current = item(latest = 12, seen = 9)
        val result = updateTrackedEpisodeCount(listOf(current), "/series/other", 15)

        assertEquals(current, result.single())
        assertEquals(3, newEpisodeCount(result.single()))
    }

    @Test
    fun openingTheTitleMarksItsNewEpisodesSeen() {
        val result = markTrackedEpisodesSeen(listOf(item(latest = 12, seen = 9)), "/series/example")

        assertEquals(0, newEpisodeCount(result.single()))
        assertEquals(12, result.single().seenEpisodeCount)
    }

    @Test
    fun automaticCheckIsThrottledToTwelveHours() {
        assertTrue(shouldCheckSeriesUpdates(0L, 100L))
        assertFalse(shouldCheckSeriesUpdates(100L, 100L + SERIES_UPDATE_CHECK_INTERVAL_MS - 1L))
        assertTrue(shouldCheckSeriesUpdates(100L, 100L + SERIES_UPDATE_CHECK_INTERVAL_MS))
    }
}
