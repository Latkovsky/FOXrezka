package com.latkovsky.rezka

import com.latkovsky.rezka.core.Card

internal data class CatalogPageMerge(
    val cards: List<Card>,
    val addedCount: Int,
    val hasMore: Boolean,
)

internal fun mergeCatalogPage(
    current: List<Card>,
    incoming: List<Card>,
    sourceHasMore: Boolean = incoming.isNotEmpty(),
): CatalogPageMerge {
    val seen = current.asSequence().map { it.path }.toHashSet()
    val uniqueIncoming = incoming.filter { seen.add(it.path) }
    return CatalogPageMerge(
        cards = current + uniqueIncoming,
        addedCount = uniqueIncoming.size,
        hasMore = sourceHasMore && (incoming.isEmpty() || uniqueIncoming.isNotEmpty()),
    )
}
