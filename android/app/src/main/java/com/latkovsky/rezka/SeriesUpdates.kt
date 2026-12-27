package com.latkovsky.rezka

internal const val SERIES_UPDATE_CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L

internal fun newEpisodeCount(item: WatchListItem): Int =
    (item.latestEpisodeCount - item.seenEpisodeCount).coerceAtLeast(0)

internal fun updateTrackedEpisodeCount(
    items: List<WatchListItem>,
    path: String,
    episodeCount: Int,
): List<WatchListItem> {
    if (episodeCount <= 0) return items
    return items.map { item ->
        if (item.path != path) {
            item
        } else if (item.latestEpisodeCount <= 0 && item.seenEpisodeCount <= 0) {
            item.copy(latestEpisodeCount = episodeCount, seenEpisodeCount = episodeCount)
        } else {
            item.copy(latestEpisodeCount = maxOf(item.latestEpisodeCount, episodeCount))
        }
    }
}

internal fun markTrackedEpisodesSeen(items: List<WatchListItem>, path: String): List<WatchListItem> =
    items.map { item ->
        if (item.path == path) item.copy(seenEpisodeCount = item.latestEpisodeCount) else item
    }

internal fun shouldCheckSeriesUpdates(lastCheckMs: Long, nowMs: Long): Boolean =
    lastCheckMs <= 0L || nowMs - lastCheckMs >= SERIES_UPDATE_CHECK_INTERVAL_MS
