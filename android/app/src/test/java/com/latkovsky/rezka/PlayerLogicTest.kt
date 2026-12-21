package com.latkovsky.rezka

import com.latkovsky.rezka.core.Episode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerLogicTest {
    private val episodes = listOf(
        Episode(seasonId = "1", episodeId = "11", title = "Серия 1"),
        Episode(seasonId = "1", episodeId = "12", title = "Серия 2"),
    )

    @Test
    fun selectsTheNextEpisodeAndStopsAtTheEnd() {
        assertEquals("12", nextEpisodeId(episodes, "11"))
        assertNull(nextEpisodeId(episodes, "12"))
    }

    @Test
    fun missingCurrentEpisodeDoesNotRestartTheSeries() {
        assertNull(nextEpisodeId(episodes, "unknown"))
        assertNull(nextEpisodeId(emptyList(), "11"))
    }
}
