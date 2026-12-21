package com.latkovsky.rezka

import com.latkovsky.rezka.core.Episode

internal fun nextEpisodeId(episodes: List<Episode>, selectedEpisodeId: String): String? {
    val selectedIndex = episodes.indexOfFirst { it.episodeId == selectedEpisodeId }
    if (selectedIndex < 0) return null
    return episodes.getOrNull(selectedIndex + 1)?.episodeId
}
