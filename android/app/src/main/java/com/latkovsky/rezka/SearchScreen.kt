package com.latkovsky.rezka

import android.content.SharedPreferences
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.latkovsky.rezka.core.Card
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import org.json.JSONArray

internal const val SEARCH_HISTORY_KEY = "search_history"
private const val MAX_SEARCH_HISTORY = 12

internal fun loadSearchHistory(prefs: SharedPreferences): List<String> = runCatching {
    val array = JSONArray(prefs.getString(SEARCH_HISTORY_KEY, "[]"))
    buildList {
        for (index in 0 until array.length()) {
            val value = array.optString(index).trim()
            if (value.isNotEmpty()) add(value)
        }
    }
}.getOrDefault(emptyList())

private fun saveSearchHistory(prefs: SharedPreferences, items: List<String>) {
    val array = JSONArray()
    items.forEach { array.put(it) }
    prefs.edit().putString(SEARCH_HISTORY_KEY, array.toString()).apply()
}

internal fun updateSearchHistory(current: List<String>, query: String): List<String> {
    val clean = query.trim()
    if (clean.isEmpty()) return current
    return (listOf(clean) + current.filterNot { it.equals(clean, ignoreCase = true) })
        .take(MAX_SEARCH_HISTORY)
}

private fun rememberSearchQuery(prefs: SharedPreferences, query: String): List<String> {
    val updated = updateSearchHistory(loadSearchHistory(prefs), query)
    saveSearchHistory(prefs, updated)
    return updated
}

private enum class SearchContentState {
    HISTORY,
    LOADING,
    RESULTS,
    EMPTY,
    ERROR,
}

@OptIn(FlowPreview::class)
@Composable
internal fun SearchScreen(
    prefs: SharedPreferences,
    onClose: () -> Unit,
    onOpen: (String) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var history by remember { mutableStateOf(loadSearchHistory(prefs)) }
    var results by remember { mutableStateOf<List<Card>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var hasMore by remember { mutableStateOf(false) }
    var page by remember { mutableIntStateOf(2) }
    var error by remember { mutableStateOf<String?>(null) }
    var moreError by remember { mutableStateOf(false) }
    var searchTick by remember { mutableIntStateOf(0) }
    var moreRetry by remember { mutableIntStateOf(0) }

    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    val gridState = rememberLazyGridState()
    val trimmed = query.trim()

    fun closeSearch() {
        keyboard?.hide()
        onClose()
    }

    BackHandler(onBack = ::closeSearch)

    LaunchedEffect(Unit) {
        delay(220)
        runCatching { focusRequester.requestFocus() }
    }

    LaunchedEffect(trimmed, searchTick) {
        error = null
        moreError = false
        results = emptyList()
        hasMore = false
        page = 2
        if (trimmed.isEmpty()) {
            loading = false
            return@LaunchedEffect
        }
        delay(420)
        loading = true
        val response = withContext(Dispatchers.IO) {
            runCatching { Core.client.searchCatalogPage(trimmed, 1u) }
        }
        response.onSuccess { pageResult ->
            results = pageResult.cards
            hasMore = pageResult.hasMore && pageResult.cards.isNotEmpty()
            page = 2
            loading = false
            history = rememberSearchQuery(prefs, trimmed)
        }.onFailure { failure ->
            error = failure.userMessage()
            loading = false
        }
    }

    LaunchedEffect(gridState, trimmed, results.size, hasMore, loading, loadingMore, moreError, page, moreRetry) {
        if (trimmed.isEmpty() || results.isEmpty() || !hasMore || loading || loadingMore || moreError) {
            return@LaunchedEffect
        }
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .collectLatest { lastVisible ->
                val total = gridState.layoutInfo.totalItemsCount
                if (total > 0 && lastVisible >= total - 6) {
                    loadingMore = true
                    val targetPage = page
                    val response = withContext(Dispatchers.IO) {
                        runCatching { Core.client.searchCatalogPage(trimmed, targetPage.toUInt()) }
                    }
                    response.onSuccess { next ->
                        val merge = mergeCatalogPage(results, next.cards, next.hasMore)
                        results = merge.cards
                        hasMore = merge.hasMore
                        if (merge.addedCount > 0) page = targetPage + 1
                    }.onFailure {
                        moreError = true
                    }
                    loadingMore = false
                }
            }
    }

    fun submitSearch() {
        val clean = query.trim()
        if (clean.isEmpty()) return
        query = clean
        history = rememberSearchQuery(prefs, clean)
        searchTick++
        keyboard?.hide()
    }

    val contentState = when {
        trimmed.isEmpty() -> SearchContentState.HISTORY
        loading && results.isEmpty() -> SearchContentState.LOADING
        error != null && results.isEmpty() -> SearchContentState.ERROR
        results.isEmpty() -> SearchContentState.EMPTY
        else -> SearchContentState.RESULTS
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Bg)
            .statusBarsPadding(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = ::closeSearch) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = TextPrimary)
            }
            Row(
                Modifier.weight(1f).padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Search, contentDescription = null, tint = TextDim, modifier = Modifier.size(20.dp))
                Spacer(Modifier.size(10.dp))
                BasicTextField(
                    value = query,
                    onValueChange = { query = it; searchTick++ },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = TextPrimary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submitSearch() }),
                    modifier = Modifier.weight(1f).focusRequester(focusRequester),
                    decorationBox = { innerTextField ->
                        if (query.isEmpty()) {
                            Text("Фильмы, сериалы, аниме…", color = TextFaint, style = MaterialTheme.typography.bodyLarge)
                        }
                        innerTextField()
                    },
                )
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = ""; searchTick++ }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Очистить", tint = TextDim, modifier = Modifier.size(18.dp))
                    }
                }
            }
            TextButton(onClick = ::submitSearch, enabled = trimmed.isNotEmpty()) {
                Text(
                    "Найти",
                    color = if (trimmed.isNotEmpty()) TextPrimary else TextFaint,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
        FoxDivider()

        AnimatedContent(
            targetState = contentState,
            transitionSpec = {
                (fadeIn(tween(240)) + slideInVertically(tween(240)) { it / 18 }) togetherWith
                    (fadeOut(tween(130)) + slideOutVertically(tween(130)) { -it / 22 })
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
            label = "search-content",
        ) { state ->
            when (state) {
                SearchContentState.HISTORY -> {
                    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                        Spacer(Modifier.height(18.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FoxSectionLabel("История поиска")
                            if (history.isNotEmpty()) {
                                Text(
                                    "Очистить",
                                    color = TextDim,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier
                                        .clickable {
                                            history = emptyList()
                                            saveSearchHistory(prefs, emptyList())
                                        }
                                        .padding(vertical = 4.dp),
                                )
                            }
                        }
                        if (history.isEmpty()) {
                            FoxEmptyState(
                                text = "Введите название фильма или сериала",
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Spacer(Modifier.height(4.dp))
                            LazyColumn(Modifier.fillMaxSize()) {
                                items(history, key = { it }) { item ->
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                query = item
                                                history = rememberSearchQuery(prefs, item)
                                                searchTick++
                                                keyboard?.hide()
                                            }
                                            .padding(vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(Icons.Default.History, contentDescription = null, tint = TextDim, modifier = Modifier.size(19.dp))
                                        Text(
                                            item,
                                            color = TextPrimary,
                                            style = MaterialTheme.typography.bodyLarge,
                                            modifier = Modifier.weight(1f).padding(horizontal = 14.dp),
                                        )
                                        IconButton(
                                            onClick = {
                                                history = history.filterNot { it == item }
                                                saveSearchHistory(prefs, history)
                                            },
                                            modifier = Modifier.size(34.dp),
                                        ) {
                                            Icon(Icons.Default.Close, contentDescription = "Удалить", tint = TextFaint, modifier = Modifier.size(17.dp))
                                        }
                                    }
                                    FoxDivider()
                                }
                            }
                        }
                    }
                }

                SearchContentState.LOADING -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    FoxLoading()
                }

                SearchContentState.ERROR -> FoxEmptyState(
                    text = error ?: "Не удалось выполнить поиск",
                    modifier = Modifier.fillMaxSize(),
                    actionText = "Повторить",
                    onAction = { searchTick++ },
                )

                SearchContentState.EMPTY -> FoxEmptyState(
                    text = "Ничего не найдено по запросу «$trimmed»",
                    modifier = Modifier.fillMaxSize(),
                )

                SearchContentState.RESULTS -> {
                    Box(Modifier.fillMaxSize()) {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Adaptive(minSize = 106.dp),
                            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 28.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(results, key = { it.path }) { card ->
                                PosterCard(card = card, onClick = { onOpen(card.path) })
                            }
                        }
                        if (loadingMore) {
                            FoxLoading(Modifier.align(Alignment.BottomCenter).padding(14.dp))
                        } else if (moreError) {
                            TextButton(
                                onClick = {
                                    moreError = false
                                    moreRetry++
                                },
                                modifier = Modifier.align(Alignment.BottomCenter).padding(6.dp),
                            ) {
                                Text("Не удалось загрузить. Повторить", color = TextPrimary)
                            }
                        }
                    }
                }
            }
        }
    }
}
