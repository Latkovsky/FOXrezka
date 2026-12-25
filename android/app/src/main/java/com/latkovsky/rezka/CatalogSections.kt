package com.latkovsky.rezka

internal data class CatalogSection(
    val key: String,
    val title: String,
    val description: String,
)

internal val FoxCatalogSections = listOf(
    CatalogSection("films", "Фильмы", "Премьеры и хиты"),
    CatalogSection("series", "Сериалы", "Сериалы и сезоны"),
    CatalogSection("cartoons", "Мультфильмы", "Семейная анимация"),
    CatalogSection("anime", "Аниме", "Японская анимация"),
    CatalogSection("doramas", "Дорамы", "Корейские сериалы и фильмы"),
)
