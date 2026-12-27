package com.latkovsky.rezka

import android.content.SharedPreferences
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.latkovsky.rezka.core.Card
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@OptIn(FlowPreview::class)
@Composable
internal fun HomeScreen(
    email: String,
    recent: List<WatchedItem>,
    favorites: List<FavoriteItem>,
    watchItems: List<WatchListItem>,
    checkingSeriesUpdates: Boolean,
    onCheckSeriesUpdates: () -> Unit,
    onWatchStatusChange: (String, WatchStatus?) -> Unit,
    premiumVoiceoversEnabled: Boolean,
    onPremiumVoiceoversChange: (Boolean) -> Unit,
    cachedHome: List<Card>,
    onHomeCardsUpdated: (List<Card>) -> Unit,
    homeNextPage: Int,
    homeHasMore: Boolean,
    onHomePaginationUpdated: (Int, Boolean) -> Unit,
    catalogCache: Map<String, CatalogSnapshot>,
    onCatalogCacheUpdated: (String, CatalogSnapshot?) -> Unit,
    prefs: SharedPreferences,
    selectedDestination: Int,
    onDestinationSelected: (Int) -> Unit,
    onContinue: (WatchedItem) -> Unit,
    onLogout: () -> Unit,
    onOpen: (String) -> Unit,
) {
    val kinds = FoxCatalogSections.map { it.key }
    val categoryTitles = FoxCatalogSections.map { it.title }
    val categoryDescriptions = FoxCatalogSections.map { it.description }
    val categoryIcons = listOf(
        Icons.Default.PlayArrow,
        Icons.Default.Person,
        Icons.Default.Person,
        Icons.Default.Person,
        Icons.Default.Person,
    )
    var category by rememberSaveable {
        mutableIntStateOf(prefs.getInt(LAST_CATEGORY_KEY, 0).coerceIn(0, kinds.lastIndex))
    }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var selectedCatalogKind by rememberSaveable { mutableStateOf<String?>(null) }
    val catalogIsActive = selectedCatalogKind != null
    val activeCatalogKind = selectedCatalogKind ?: kinds[category]
    val catalogCacheKey = "category:$activeCatalogKind"
    val cachedCatalog = catalogCache[catalogCacheKey]
    var showRecentHistory by rememberSaveable {
        mutableStateOf(prefs.getBoolean("show_recent_history", false))
    }
    var selectedWatchStatusName by rememberSaveable {
        mutableStateOf(prefs.getString("selected_watch_status", WatchStatus.WATCHING.name) ?: WatchStatus.WATCHING.name)
    }
    val statusTabBounds = remember { mutableStateMapOf<WatchStatus, Rect>() }
    var draggedWatchPath by remember { mutableStateOf<String?>(null) }
    var dragPosition by remember { mutableStateOf<Offset?>(null) }
    var homeCards by remember { mutableStateOf(cachedHome) }
    val additionalHomeCards = remember(homeCards) { homeCards }
    var catalogCards by remember(catalogCacheKey) {
        mutableStateOf(cachedCatalog?.cards.orEmpty())
    }
    var homeLoading by remember { mutableStateOf(cachedHome.isEmpty()) }
    var homeLoadingMore by remember { mutableStateOf(false) }
    var canLoadHomeMore by remember { mutableStateOf(homeHasMore) }
    var homeMoreError by remember { mutableStateOf(false) }
    var homePage by remember { mutableIntStateOf(homeNextPage) }
    var homeRetry by remember { mutableIntStateOf(0) }
    var catalogLoading by remember { mutableStateOf(false) }
    var catalogLoadingMore by remember { mutableStateOf(false) }
    var catalogHasMore by remember(catalogCacheKey) {
        mutableStateOf(cachedCatalog?.hasMore ?: false)
    }
    var catalogMoreError by remember { mutableStateOf(false) }
    var catalogPage by remember(catalogCacheKey) {
        mutableIntStateOf(cachedCatalog?.nextPage ?: 2)
    }
    var catalogRetry by remember { mutableIntStateOf(0) }
    var homeError by remember { mutableStateOf<String?>(null) }
    var catalogError by remember { mutableStateOf<String?>(null) }
    var homeRefresh by remember { mutableIntStateOf(0) }
    var catalogRefresh by remember { mutableIntStateOf(0) }

    val homeGridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = prefs.getInt("${HOME_SCROLL_KEY}_index", 0),
        initialFirstVisibleItemScrollOffset = prefs.getInt("${HOME_SCROLL_KEY}_offset", 0),
    )
    val catalogScrollKey = "catalog_scroll_$activeCatalogKind"
    val catalogGridState = key(activeCatalogKind) {
        rememberLazyGridState(
            initialFirstVisibleItemIndex = prefs.getInt("${catalogScrollKey}_index", 0),
            initialFirstVisibleItemScrollOffset = prefs.getInt("${catalogScrollKey}_offset", 0),
        )
    }
    val profileListState = rememberLazyListState(
        initialFirstVisibleItemIndex = prefs.getInt("profile_scroll_index", 0),
        initialFirstVisibleItemScrollOffset = prefs.getInt("profile_scroll_offset", 0),
    )
    val recentListState = rememberLazyListState(
        initialFirstVisibleItemIndex = prefs.getInt("recent_scroll_index", 0),
        initialFirstVisibleItemScrollOffset = prefs.getInt("recent_scroll_offset", 0),
    )

    LaunchedEffect(homeGridState) {
        snapshotFlow {
            homeGridState.firstVisibleItemIndex to homeGridState.firstVisibleItemScrollOffset
        }.distinctUntilChanged().debounce(250).collect { (index, offset) ->
            prefs.edit()
                .putInt("${HOME_SCROLL_KEY}_index", index)
                .putInt("${HOME_SCROLL_KEY}_offset", offset)
                .apply()
        }
    }

    LaunchedEffect(catalogGridState, catalogScrollKey) {
        snapshotFlow {
            catalogGridState.firstVisibleItemIndex to catalogGridState.firstVisibleItemScrollOffset
        }.distinctUntilChanged().debounce(250).collect { (index, offset) ->
            prefs.edit()
                .putInt("${catalogScrollKey}_index", index)
                .putInt("${catalogScrollKey}_offset", offset)
                .apply()
        }
    }

    LaunchedEffect(profileListState) {
        snapshotFlow { profileListState.firstVisibleItemIndex to profileListState.firstVisibleItemScrollOffset }
            .distinctUntilChanged().debounce(250).collect { (index, offset) ->
                prefs.edit().putInt("profile_scroll_index", index).putInt("profile_scroll_offset", offset).apply()
            }
    }

    LaunchedEffect(recentListState) {
        snapshotFlow { recentListState.firstVisibleItemIndex to recentListState.firstVisibleItemScrollOffset }
            .distinctUntilChanged().debounce(250).collect { (index, offset) ->
                prefs.edit().putInt("recent_scroll_index", index).putInt("recent_scroll_offset", offset).apply()
            }
    }

    LaunchedEffect(selectedDestination) {
        if (selectedDestination != 2) {
            showRecentHistory = false
            prefs.edit().putBoolean("show_recent_history", false).apply()
        }
    }

    BackHandler(enabled = selectedDestination == 2 && showRecentHistory) {
        showRecentHistory = false
        prefs.edit().putBoolean("show_recent_history", false).apply()
    }

    BackHandler(enabled = selectedDestination == 1 && catalogIsActive) {
        selectedCatalogKind = null
    }

    LaunchedEffect(homeRefresh) {
        if (homeRefresh == 0 && homeCards.isNotEmpty()) return@LaunchedEffect
        homeLoading = homeCards.isEmpty()
        homeError = null
        val result = withContext(Dispatchers.IO) {
            runCatching { Core.client.homepageCatalogPage(1u) }
        }
        result
            .onSuccess { page ->
                homeCards = page.cards
                homePage = 2
                canLoadHomeMore = page.hasMore
                onHomePaginationUpdated(homePage, canLoadHomeMore)
                homeMoreError = false
                onHomeCardsUpdated(homeCards)
                saveCachedHomepage(prefs, homeCards)
            }
            .onFailure {
                homeError = it.userMessage()
            }
        homeLoading = false
    }

    LaunchedEffect(
        selectedDestination,
        homeCards.size,
        canLoadHomeMore,
        homeLoading,
        homeMoreError,
        homePage,
        homeRetry,
    ) {
        if (selectedDestination != 0 || !canLoadHomeMore ||
            homeLoading || homeLoadingMore || homeMoreError
        ) {
            return@LaunchedEffect
        }
        snapshotFlow { homeGridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .collectLatest { lastVisible ->
                val itemCount = homeGridState.layoutInfo.totalItemsCount
                if (homeCards.isNotEmpty() && itemCount > 0 && lastVisible >= itemCount - 5) {
                    homeLoadingMore = true
                    val page = homePage
                    val result = withContext(Dispatchers.IO) {
                        runCatching { Core.client.homepageCatalogPage(page.toUInt()) }
                    }
                    result
                        .onSuccess { nextPageResult ->
                            val merge = mergeCatalogPage(
                                homeCards,
                                nextPageResult.cards,
                                nextPageResult.hasMore,
                            )
                            canLoadHomeMore = merge.hasMore
                            if (merge.addedCount > 0) {
                                homeCards = merge.cards
                                homePage = page + 1
                                onHomeCardsUpdated(merge.cards)
                                saveCachedHomepage(prefs, merge.cards)
                            }
                            onHomePaginationUpdated(homePage, canLoadHomeMore)
                        }
                        .onFailure { homeMoreError = true }
                    homeLoadingMore = false
                }
            }
    }

    LaunchedEffect(selectedDestination, catalogCacheKey, catalogRefresh, catalogIsActive) {
        if (selectedDestination != 1 || !catalogIsActive) return@LaunchedEffect
        if (catalogCacheKey in catalogCache && catalogRefresh == 0) {
            val snapshot = catalogCache.getValue(catalogCacheKey)
            catalogCards = snapshot.cards
            catalogPage = snapshot.nextPage
            catalogHasMore = snapshot.hasMore
            catalogLoading = false
            catalogError = null
            return@LaunchedEffect
        }
        catalogLoading = true
        catalogMoreError = false
        catalogError = null
        val result = withContext(Dispatchers.IO) {
            runCatching { Core.client.categoryCatalogPage(activeCatalogKind, 1u) }
        }
        result
            .onSuccess { page ->
                catalogCards = page.cards
                catalogHasMore = page.hasMore
                catalogPage = 2
                onCatalogCacheUpdated(
                    catalogCacheKey,
                    CatalogSnapshot(catalogCards, catalogPage, catalogHasMore),
                )
            }
            .onFailure {
                catalogError = it.userMessage()
            }
        catalogLoading = false
    }

    LaunchedEffect(
        selectedDestination,
        activeCatalogKind,
        catalogIsActive,
        catalogCacheKey,
        catalogCards.size,
        catalogHasMore,
        catalogLoading,
        catalogMoreError,
        catalogPage,
        catalogRetry,
    ) {
        if (selectedDestination != 1 || !catalogIsActive || catalogLoading || catalogLoadingMore ||
            !catalogHasMore || catalogMoreError
        ) {
            return@LaunchedEffect
        }
        snapshotFlow { catalogGridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .collectLatest { lastVisible ->
                if (catalogCards.isEmpty() || lastVisible >= catalogGridState.layoutInfo.totalItemsCount - 5) {
                    catalogLoadingMore = true
                    val page = catalogPage
                    val result = withContext(Dispatchers.IO) {
                        runCatching { Core.client.categoryCatalogPage(activeCatalogKind, page.toUInt()) }
                    }
                    result
                        .onSuccess { rawNext ->
                            val merge = mergeCatalogPage(catalogCards, rawNext.cards, rawNext.hasMore)
                            catalogHasMore = merge.hasMore
                            if (merge.addedCount > 0) {
                                catalogCards = merge.cards
                            }
                            if (merge.hasMore || merge.addedCount > 0) catalogPage = page + 1
                            onCatalogCacheUpdated(
                                catalogCacheKey,
                                CatalogSnapshot(catalogCards, catalogPage, catalogHasMore),
                            )
                        }
                        .onFailure { catalogMoreError = true }
                    catalogLoadingMore = false
                }
            }
    }

    Box(Modifier.fillMaxSize().background(Bg)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "FOXREZKA",
                    color = TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 2.4.sp,
                )
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { searchOpen = true }) {
                    Icon(Icons.Default.Search, contentDescription = "Поиск", tint = TextPrimary)
                }
                IconButton(onClick = { onDestinationSelected(2) }) {
                    Box(
                        Modifier
                            .size(32.dp)
                            .border(1.dp, Outline, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            email.take(1).uppercase().ifBlank { "•" },
                            color = TextPrimary,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }

            when (selectedDestination) {
                0 -> HomeTab(
                    recent = recent,
                    homeCards = homeCards,
                    additionalHomeCards = additionalHomeCards,
                    homeGridState = homeGridState,
                    homeLoading = homeLoading,
                    homeError = homeError,
                    homeCardsEmptyError = homeError,
                    homeLoadingMore = homeLoadingMore,
                    homeMoreError = homeMoreError,
                    prefs = prefs,
                    onRefresh = { homeRefresh++ },
                    onRetryMore = {
                        homeMoreError = false
                        homeRetry++
                    },
                    onContinue = onContinue,
                    onOpen = onOpen,
                    onSelectCategory = { index ->
                        category = index
                        selectedCatalogKind = kinds[index]
                        prefs.edit().putInt(LAST_CATEGORY_KEY, index).apply()
                        onDestinationSelected(1)
                    },
                    categoryTitles = categoryTitles,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )

                1 -> CatalogTab(
                    categoryTitles = categoryTitles,
                    categoryDescriptions = categoryDescriptions,
                    categoryIcons = categoryIcons,
                    selectedCatalogKind = selectedCatalogKind,
                    activeCatalogKind = activeCatalogKind,
                    catalogCards = catalogCards,
                    catalogGridState = catalogGridState,
                    catalogLoading = catalogLoading,
                    catalogError = catalogError,
                    catalogLoadingMore = catalogLoadingMore,
                    catalogMoreError = catalogMoreError,
                    onSelectCategory = { index ->
                        category = index
                        selectedCatalogKind = kinds[index]
                        prefs.edit().putInt(LAST_CATEGORY_KEY, index).apply()
                    },
                    onBackToSections = { selectedCatalogKind = null },
                    onRefresh = {
                        onCatalogCacheUpdated(catalogCacheKey, null)
                        catalogRefresh++
                    },
                    onRetryMore = {
                        catalogMoreError = false
                        catalogRetry++
                    },
                    onOpen = onOpen,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )

                2 -> if (showRecentHistory) {
                    RecentHistoryTab(
                        recent = recent,
                        listState = recentListState,
                        onBack = {
                            showRecentHistory = false
                            prefs.edit().putBoolean("show_recent_history", false).apply()
                        },
                        onOpen = onOpen,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                } else {
                    ProfileTab(
                        email = email,
                        recent = recent,
                        favorites = favorites,
                        watchItems = watchItems,
                        checkingSeriesUpdates = checkingSeriesUpdates,
                        onCheckSeriesUpdates = onCheckSeriesUpdates,
                        selectedWatchStatusName = selectedWatchStatusName,
                        onSelectWatchStatus = { status ->
                            selectedWatchStatusName = status.name
                            prefs.edit().putString("selected_watch_status", status.name).apply()
                        },
                        statusTabBounds = statusTabBounds,
                        draggedWatchPath = draggedWatchPath,
                        dragPosition = dragPosition,
                        prefs = prefs,
                        listState = profileListState,
                        onDragStart = { path, position ->
                            draggedWatchPath = path
                            dragPosition = position
                        },
                        onDrag = { position -> dragPosition = position },
                        onDragEnd = { item ->
                            val target = dragPosition?.let { position ->
                                WatchStatus.entries.firstOrNull { status ->
                                    statusTabBounds[status]?.contains(position) == true
                                }
                            }
                            if (target != null && target != item.status) {
                                onWatchStatusChange(item.path, target)
                                selectedWatchStatusName = target.name
                            }
                            draggedWatchPath = null
                            dragPosition = null
                        },
                        onDragCancel = {
                            draggedWatchPath = null
                            dragPosition = null
                        },
                        onContinue = onContinue,
                        onOpenRecent = {
                            showRecentHistory = true
                            prefs.edit().putBoolean("show_recent_history", true).apply()
                        },
                        onOpen = onOpen,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                }

                else -> SettingsScreen(
                    premiumVoiceoversEnabled = premiumVoiceoversEnabled,
                    onPremiumVoiceoversChange = onPremiumVoiceoversChange,
                    onLogout = onLogout,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }

            FoxBottomBar(
                selected = selectedDestination,
                onSelect = onDestinationSelected,
            )
        }

        AnimatedVisibility(
            visible = searchOpen,
            enter = fadeIn(tween(200)) + slideInVertically(tween(260)) { -it / 9 },
            exit = fadeOut(tween(150)) + slideOutVertically(tween(190)) { -it / 11 },
            modifier = Modifier.fillMaxSize(),
        ) {
            SearchScreen(
                prefs = prefs,
                onClose = { searchOpen = false },
                onOpen = { path ->
                    searchOpen = false
                    onOpen(path)
                },
            )
        }
    }
}

@Composable
private fun HomeTab(
    recent: List<WatchedItem>,
    homeCards: List<Card>,
    additionalHomeCards: List<Card>,
    homeGridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    homeLoading: Boolean,
    homeError: String?,
    homeCardsEmptyError: String?,
    homeLoadingMore: Boolean,
    homeMoreError: Boolean,
    prefs: SharedPreferences,
    onRefresh: () -> Unit,
    onRetryMore: () -> Unit,
    onContinue: (WatchedItem) -> Unit,
    onOpen: (String) -> Unit,
    onSelectCategory: (Int) -> Unit,
    categoryTitles: List<String>,
    modifier: Modifier = Modifier,
) {
    Box(modifier) {
        when {
            homeLoading && homeCards.isEmpty() -> HomeSkeleton(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp))

            homeError != null && homeCards.isEmpty() -> FoxEmptyState(
                text = homeError,
                modifier = Modifier.fillMaxSize(),
                actionText = "Повторить",
                onAction = onRefresh,
            )

            homeCards.isEmpty() -> FoxEmptyState(
                text = "На главной Rezka пока нет подборки для показа",
                modifier = Modifier.fillMaxSize(),
            )

            else -> LazyVerticalGrid(
                state = homeGridState,
                columns = GridCells.Adaptive(minSize = 108.dp),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (recent.any { it.positionMs > 0 }) {
                    item(key = "home-continue", span = { GridItemSpan(maxLineSpan) }) {
                        ContinueWatchingSection(recent, prefs, onContinue)
                    }
                }
                item(key = "home-categories", span = { GridItemSpan(maxLineSpan) }) {
                    HomeCategoryShortcuts(
                        titles = categoryTitles,
                        onSelect = onSelectCategory,
                    )
                }
                item(key = "home-catalog-title", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        "ПОДБОРКА REZKA",
                        color = TextDim,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                items(additionalHomeCards, key = { it.path }) { card ->
                    PosterCard(card = card, onClick = { onOpen(card.path) })
                }
            }
        }

        if (homeLoadingMore) {
            FoxLoading(Modifier.align(Alignment.BottomCenter).padding(12.dp))
        } else if (homeMoreError) {
            TextButton(
                onClick = onRetryMore,
                modifier = Modifier.align(Alignment.BottomCenter).padding(6.dp),
            ) {
                Text("Не удалось загрузить. Повторить", color = TextPrimary)
            }
        }
    }
}

@Composable
private fun HomeSkeleton(modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Box(Modifier.width(140.dp).height(10.dp).background(SurfaceDark))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(3) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(2f / 3f)
                            .clip(RoundedCornerShape(4.dp))
                            .background(SurfaceDark),
                    )
                    Box(Modifier.fillMaxWidth(0.82f).height(10.dp).background(SurfaceDark))
                    Box(Modifier.fillMaxWidth(0.55f).height(8.dp).background(SurfaceDark))
                }
            }
        }
    }
}

@Composable
private fun HomeCategoryShortcuts(
    titles: List<String>,
    onSelect: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FoxSectionLabel("Разделы")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            itemsIndexed(titles) { index, title ->
                Row(
                    Modifier.clickable { onSelect(index) }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "0${index + 1}",
                        color = TextFaint,
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        title,
                        color = TextPrimary,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun ContinueWatchingSection(
    recent: List<WatchedItem>,
    prefs: SharedPreferences,
    onContinue: (WatchedItem) -> Unit,
) {
    val items = recent.filter { it.positionMs > 0 }.take(10)
    if (items.isEmpty()) return
    Column {
        FoxSectionLabel("Продолжить просмотр")
        Spacer(Modifier.height(10.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            items(items, key = { "continue:${it.path}" }) { watched ->
                ContinueCard(watched, prefs, onContinue)
            }
        }
    }
}

@Composable
private fun ContinueCard(
    watched: WatchedItem,
    prefs: SharedPreferences,
    onContinue: (WatchedItem) -> Unit,
) {
    Row(
        Modifier
            .width(244.dp)
            .clickable { onContinue(watched) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FoxPosterImage(
            url = watched.poster,
            contentDescription = watched.title,
            modifier = Modifier.size(48.dp, 70.dp).clip(RoundedCornerShape(3.dp)),
            widthPx = 180,
            heightPx = 270,
        )
        Column(Modifier.padding(start = 11.dp).weight(1f)) {
            Text(
                watched.title,
                color = TextPrimary,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                watched.subtitle.ifBlank { "Продолжить" },
                color = TextDim,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val duration = prefs.getLong(
                "duration:${watched.path}|${watched.translatorId}|${watched.seasonId}|${watched.episodeId}",
                0L,
            )
            if (duration > 0) {
                val fraction = (watched.positionMs.toFloat() / duration).coerceIn(0f, 1f)
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth().height(2.dp).background(Outline)) {
                    Box(Modifier.fillMaxWidth(fraction).height(2.dp).background(Accent))
                }
            }
        }
    }
}

@Composable
private fun CatalogTab(
    categoryTitles: List<String>,
    categoryDescriptions: List<String>,
    categoryIcons: List<ImageVector>,
    selectedCatalogKind: String?,
    activeCatalogKind: String,
    catalogCards: List<Card>,
    catalogGridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    catalogLoading: Boolean,
    catalogError: String?,
    catalogLoadingMore: Boolean,
    catalogMoreError: Boolean,
    onSelectCategory: (Int) -> Unit,
    onBackToSections: () -> Unit,
    onRefresh: () -> Unit,
    onRetryMore: () -> Unit,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (selectedCatalogKind == null) {
        Column(modifier) {
            Column(Modifier.padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 10.dp)) {
                Text(
                    "Каталог",
                    color = TextPrimary,
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Выберите раздел",
                    color = TextDim,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(FoxCatalogSections) { index, section ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onSelectCategory(index) }
                            .padding(horizontal = 20.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "0${index + 1}",
                                color = TextFaint,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.width(34.dp),
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    section.title,
                                    color = TextPrimary,
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    section.description,
                                    color = TextDim,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                tint = TextFaint,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        FoxDivider()
                    }
                }
            }
        }
    } else {
        val activeTitle = FoxCatalogSections.firstOrNull { it.key == activeCatalogKind }?.title.orEmpty()
        Column(modifier) {
            Row(
                Modifier.fillMaxWidth().padding(start = 8.dp, end = 20.dp, top = 2.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBackToSections) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "К разделам", tint = TextPrimary)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        activeTitle,
                        color = TextPrimary,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "Раздел каталога",
                        color = TextDim,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    catalogLoading && catalogCards.isEmpty() -> FoxLoading(Modifier.fillMaxSize())

                    catalogError != null && catalogCards.isEmpty() -> FoxEmptyState(
                        text = catalogError,
                        modifier = Modifier.fillMaxSize(),
                        actionText = "Повторить",
                        onAction = onRefresh,
                    )

                    catalogCards.isEmpty() -> FoxEmptyState(
                        text = "В этом разделе пока ничего нет",
                        modifier = Modifier.fillMaxSize(),
                    )

                    else -> LazyVerticalGrid(
                        state = catalogGridState,
                        columns = GridCells.Adaptive(minSize = 106.dp),
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 28.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        if (catalogError != null) {
                            item(key = "catalog-refresh-error", span = { GridItemSpan(maxLineSpan) }) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        "Не удалось обновить каталог. Показаны сохранённые данные.",
                                        color = TextDim,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(onClick = onRefresh) { Text("Повторить", color = TextPrimary) }
                                }
                            }
                        }
                        items(catalogCards, key = { it.path }) { card ->
                            PosterCard(card = card, onClick = { onOpen(card.path) })
                        }
                    }
                }
                if (catalogLoadingMore) {
                    FoxLoading(Modifier.align(Alignment.BottomCenter).padding(12.dp))
                } else if (catalogMoreError) {
                    TextButton(
                        onClick = onRetryMore,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(6.dp),
                    ) {
                        Text("Не удалось загрузить. Повторить", color = TextPrimary)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileTab(
    email: String,
    recent: List<WatchedItem>,
    favorites: List<FavoriteItem>,
    watchItems: List<WatchListItem>,
    checkingSeriesUpdates: Boolean,
    onCheckSeriesUpdates: () -> Unit,
    selectedWatchStatusName: String,
    onSelectWatchStatus: (WatchStatus) -> Unit,
    statusTabBounds: MutableMap<WatchStatus, Rect>,
    draggedWatchPath: String?,
    dragPosition: Offset?,
    prefs: SharedPreferences,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onDragStart: (String, Offset?) -> Unit,
    onDrag: (Offset?) -> Unit,
    onDragEnd: (WatchListItem) -> Unit,
    onDragCancel: () -> Unit,
    onContinue: (WatchedItem) -> Unit,
    onOpenRecent: () -> Unit,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedWatchStatus = WatchStatus.entries.firstOrNull { it.name == selectedWatchStatusName }
        ?: WatchStatus.WATCHING
    val statusItems = watchItems.filter { it.status == selectedWatchStatus }

    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp),
    ) {
        item(key = "profile-title") {
            Text(
                "Профиль",
                color = TextPrimary,
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 8.dp, bottom = 14.dp),
            )
        }
        item(key = "profile-identity") {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(56.dp).border(1.dp, Outline, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        email.take(1).uppercase().ifBlank { "•" },
                        color = TextPrimary,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Column(Modifier.padding(start = 14.dp).weight(1f)) {
                    Text(
                        email.ifBlank { "Аккаунт FOXrezka" },
                        color = TextPrimary,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Аккаунт FOXrezka",
                        color = TextDim,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            FoxDivider()
        }
        item(key = "profile-stats") {
            Row(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
                WatchStatus.entries.forEach { status ->
                    val active = status == selectedWatchStatus
                    val count = watchItems.count { it.status == status }
                    Column(
                        Modifier
                            .weight(1f)
                            .onGloballyPositioned { coordinates ->
                                statusTabBounds[status] = coordinates.boundsInRoot()
                            }
                            .clickable { onSelectWatchStatus(status) }
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.Start,
                    ) {
                        Text(
                            count.toString(),
                            color = if (active) TextPrimary else TextDim,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            status.title,
                            color = if (active) TextPrimary else TextDim,
                            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.2.sp),
                            maxLines = 1,
                        )
                        Spacer(Modifier.height(8.dp))
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .background(if (active) Accent else Color.Transparent),
                        )
                    }
                }
            }
        }
        if (selectedWatchStatus == WatchStatus.WATCHING) {
            item(key = "series-update-check") {
                val newCount = statusItems.sumOf(::newEpisodeCount)
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        if (newCount > 0) "Новых серий: $newCount" else "Проверить новые серии",
                        color = if (newCount > 0) Accent else TextDim,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    FoxOutlineButton(
                        text = if (checkingSeriesUpdates) "Проверяем…" else "Проверить",
                        onClick = onCheckSeriesUpdates,
                        enabled = !checkingSeriesUpdates,
                        icon = if (checkingSeriesUpdates) null else Icons.Default.Refresh,
                    )
                }
            }
        }
        if (recent.any { it.positionMs > 0 }) {
            item(key = "profile-continue") {
                ContinueWatchingSection(
                    recent = recent,
                    prefs = prefs,
                    onContinue = onContinue,
                )
                Spacer(Modifier.height(18.dp))
            }
        }
        item(key = "profile-recent-link") {
            Column {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenRecent)
                        .padding(vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Смотрели недавно",
                            color = TextPrimary,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "${recent.size} фильмов и сериалов",
                            color = TextDim,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = TextDim,
                        modifier = Modifier.size(20.dp),
                    )
                }
                FoxDivider()
            }
        }
        item(key = "watch-list-title") {
            FoxSectionLabel(
                "Мои списки",
                modifier = Modifier.padding(top = 20.dp, bottom = 8.dp),
            )
        }
        if (statusItems.isEmpty()) {
            item(key = "watch-list-empty") {
                Text(
                    "Здесь появятся выбранные фильмы и сериалы. Удерживайте строку и перетащите её на другой статус.",
                    color = TextDim,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(bottom = 14.dp),
                )
            }
        } else {
            items(statusItems, key = { "watch:${it.path}" }) { item ->
                var itemCoordinates by remember(item.path) {
                    mutableStateOf<LayoutCoordinates?>(null)
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onOpen(item.path) }
                        .onGloballyPositioned { itemCoordinates = it }
                        .pointerInput(item.path) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { local ->
                                    onDragStart(item.path, itemCoordinates?.localToRoot(local))
                                },
                                onDrag = { change, _ ->
                                    onDrag(itemCoordinates?.localToRoot(change.position))
                                    change.consume()
                                },
                                onDragEnd = { onDragEnd(item) },
                                onDragCancel = onDragCancel,
                            )
                        },
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(if (draggedWatchPath == item.path) SurfaceDark else Color.Transparent)
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FoxPosterImage(
                            url = item.poster,
                            contentDescription = null,
                            modifier = Modifier.size(44.dp, 62.dp).clip(RoundedCornerShape(3.dp)),
                            widthPx = 180,
                            heightPx = 270,
                        )
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(
                                item.title,
                                color = TextPrimary,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (item.info.isNotBlank()) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    item.info,
                                    color = TextDim,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            val newEpisodes = newEpisodeCount(item)
                            if (newEpisodes > 0) {
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    "+$newEpisodes новых серий",
                                    color = Accent,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        Icon(
                            Icons.Default.DragHandle,
                            contentDescription = "Перетащить",
                            tint = TextFaint,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    FoxDivider()
                }
            }
        }
        item(key = "favorites-title") {
            FoxSectionLabel(
                "Избранное",
                modifier = Modifier.padding(top = 20.dp, bottom = 8.dp),
            )
        }
        if (favorites.isEmpty()) {
            item(key = "favorites-empty") {
                Text(
                    "Добавляйте фильмы и сериалы в избранное со страницы описания.",
                    color = TextDim,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(bottom = 14.dp),
                )
            }
        } else {
            items(favorites, key = { "favorite:${it.path}" }) { favorite ->
                Column(
                    Modifier.fillMaxWidth().clickable { onOpen(favorite.path) },
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FoxPosterImage(
                            url = favorite.poster,
                            contentDescription = null,
                            modifier = Modifier.size(44.dp, 62.dp).clip(RoundedCornerShape(3.dp)),
                            widthPx = 180,
                            heightPx = 270,
                        )
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(
                                favorite.title,
                                color = TextPrimary,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (favorite.info.isNotBlank()) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    favorite.info,
                                    color = TextDim,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Icon(
                            Icons.Default.Favorite,
                            contentDescription = "В избранном",
                            tint = Accent,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    FoxDivider()
                }
            }
        }
    }
}

@Composable
private fun RecentHistoryTab(
    recent: List<WatchedItem>,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().padding(start = 8.dp, end = 20.dp, top = 4.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = TextPrimary)
            }
            Text(
                "История просмотра",
                color = TextPrimary,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (recent.isEmpty()) {
            FoxEmptyState(
                text = "Здесь появятся фильмы и серии, которые вы запустите.",
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp),
            ) {
                items(recent, key = { it.path }) { watched ->
                    Column(Modifier.fillMaxWidth().clickable { onOpen(watched.path) }) {
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FoxPosterImage(
                                url = watched.poster,
                                contentDescription = null,
                                modifier = Modifier.size(44.dp, 62.dp).clip(RoundedCornerShape(3.dp)),
                                widthPx = 180,
                                heightPx = 270,
                            )
                            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                                Text(
                                    watched.title,
                                    color = TextPrimary,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (watched.subtitle.isNotBlank()) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        watched.subtitle,
                                        color = TextDim,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    DateFormat.getDateTimeInstance(
                                        DateFormat.MEDIUM,
                                        DateFormat.SHORT,
                                    ).format(Date(watched.watchedAt)),
                                    color = TextFaint,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                            Icon(
                                Icons.Default.PlayArrow,
                                contentDescription = "Открыть",
                                tint = TextDim,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        FoxDivider()
                    }
                }
            }
        }
    }
}
