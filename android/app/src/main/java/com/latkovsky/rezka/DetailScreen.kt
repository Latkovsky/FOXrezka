package com.latkovsky.rezka

import android.content.SharedPreferences
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.latkovsky.rezka.core.MovieDetail
import com.latkovsky.rezka.core.Translator
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.debounce

@OptIn(ExperimentalLayoutApi::class, FlowPreview::class)
@Composable
internal fun DetailScreen(
    detail: MovieDetail,
    prefs: SharedPreferences,
    resumeItem: WatchedItem?,
    watchStatus: WatchStatus?,
    isFavorite: Boolean,
    newEpisodeCount: Int,
    busy: Boolean,
    premiumVoiceoversEnabled: Boolean,
    onBack: () -> Unit,
    onToggleFavorite: () -> Unit,
    onWatchStatusChange: (WatchStatus?) -> Unit,
    onPlay: (String, String, String) -> Unit,
) {
    val availableTranslators = remember(detail.path, premiumVoiceoversEnabled) {
        detail.translators.filter { premiumVoiceoversEnabled || !it.premium }
    }
    var translator by remember(detail.path) {
        mutableStateOf(
            resumeItem?.translatorId?.takeIf { id -> availableTranslators.any { it.id == id } }
                ?: detail.defaultTranslator.takeIf { id -> availableTranslators.any { it.id == id } }
                ?: availableTranslators.firstOrNull()?.id.orEmpty(),
        )
    }
    LaunchedEffect(availableTranslators, translator) {
        if (availableTranslators.none { it.id == translator }) {
            translator = resumeItem?.translatorId?.takeIf { id -> availableTranslators.any { it.id == id } }
                ?: detail.defaultTranslator.takeIf { id -> availableTranslators.any { it.id == id } }
                ?: availableTranslators.firstOrNull()?.id.orEmpty()
        }
    }
    var season by remember(detail.path) {
        mutableStateOf(
            resumeItem?.seasonId?.takeIf { it.isNotBlank() }
                ?: detail.defaultSeason.ifBlank { detail.seasons.firstOrNull()?.id ?: "" },
        )
    }
    var episode by remember(detail.path) {
        mutableStateOf(
            resumeItem?.episodeId?.takeIf { it.isNotBlank() }
                ?: detail.defaultEpisode.ifBlank {
                    detail.seasons.firstOrNull()?.episodes?.firstOrNull()?.episodeId ?: ""
                },
        )
    }

    val detailScrollKey = "detail_scroll:${detail.path}"
    val detailScrollState = key(detail.path) {
        rememberScrollState(prefs.getInt(detailScrollKey, 0).coerceAtLeast(0))
    }
    LaunchedEffect(detailScrollState, detailScrollKey) {
        snapshotFlow { detailScrollState.value }
            .distinctUntilChanged()
            .debounce(250)
            .collect { position ->
                prefs.edit().putInt(detailScrollKey, position).apply()
            }
    }

    BackHandler(onBack = onBack)

    Column(Modifier.fillMaxSize().background(Bg)) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(detailScrollState),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Start,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = TextPrimary)
                }
            }

            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .height(340.dp)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(4.dp))
                        .border(1.dp, Outline, RoundedCornerShape(4.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    FoxPosterImage(
                        url = detail.poster,
                        contentDescription = detail.title,
                        modifier = Modifier.fillMaxSize(),
                        widthPx = 720,
                        heightPx = 1080,
                        contentScale = ContentScale.Crop,
                    )
                }
            }

            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                Spacer(Modifier.height(20.dp))
                Text(
                    detail.title,
                    color = TextPrimary,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (detail.originalTitle.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        detail.originalTitle,
                        color = TextDim,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val meta = listOfNotNull(
                    detail.releaseDate.takeIf { it.isNotBlank() },
                    detail.runtime.takeIf { it.isNotBlank() },
                    if (detail.isSeries && detail.episodeCount > 0u) "${detail.episodeCount} серий" else null,
                    detail.rating.takeIf { it.isNotBlank() }?.let { "★ $it" },
                )
                if (meta.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        meta.joinToString("  ·  "),
                        color = TextDim,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (detail.genres.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        detail.genres,
                        color = TextDim,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(Modifier.height(20.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FoxPrimaryButton(
                        onClick = { onPlay(translator, season, episode) },
                        enabled = !busy,
                        modifier = Modifier.height(46.dp),
                        text = if (detail.isSeries) "Смотреть серию" else "Смотреть",
                        icon = Icons.Default.PlayArrow,
                    )
                    FoxOutlineButton(
                        text = if (isFavorite) "В избранном" else "В избранное",
                        onClick = onToggleFavorite,
                        modifier = Modifier.weight(1f).height(46.dp),
                        icon = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    )
                }

                Spacer(Modifier.height(24.dp))
                FoxDivider()
                Spacer(Modifier.height(20.dp))

                FoxSectionLabel("Мой статус")
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WatchStatus.entries.forEach { status ->
                        FoxChoiceButton(
                            text = status.title,
                            selected = watchStatus == status,
                            onClick = {
                                onWatchStatusChange(if (watchStatus == status) null else status)
                            },
                        )
                    }
                }

                if (detail.description.isNotBlank()) {
                    Spacer(Modifier.height(24.dp))
                    FoxDivider()
                    Spacer(Modifier.height(20.dp))
                    FoxSectionLabel("О сюжете")
                    Spacer(Modifier.height(10.dp))
                    Text(
                        detail.description,
                        color = Color(0xFFC9C9CC),
                        style = MaterialTheme.typography.bodyMedium,
                        lineHeight = 23.sp,
                    )
                }

                if (availableTranslators.isNotEmpty()) {
                    Spacer(Modifier.height(24.dp))
                    FoxDivider()
                }
            }

            if (availableTranslators.isNotEmpty()) {
                Spacer(Modifier.height(20.dp))
                FoxSectionLabel("Озвучка", Modifier.padding(horizontal = 20.dp))
                Spacer(Modifier.height(12.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(availableTranslators, key = { it.id }) { item ->
                        TranslatorCard(
                            translator = item,
                            selected = translator == item.id,
                            onClick = { translator = item.id },
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))
            }

            if (newEpisodeCount > 0 && detail.seasons.isNotEmpty()) {
                val latestSeason = detail.seasons.lastOrNull { it.episodes.isNotEmpty() }
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                    FoxDivider()
                    Spacer(Modifier.height(16.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            "Новые серии: +$newEpisodeCount",
                            color = Accent,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        if (latestSeason != null) {
                            FoxOutlineButton(
                                text = "К последней",
                                onClick = {
                                    season = latestSeason.id
                                    episode = latestSeason.episodes.last().episodeId
                                },
                                tint = Accent,
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }

            if (detail.seasons.isNotEmpty()) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                    FoxDivider()
                    Spacer(Modifier.height(20.dp))
                    FoxSectionLabel("Сезон")
                }
                Spacer(Modifier.height(12.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(detail.seasons, key = { it.id }) { s ->
                        FoxChoiceButton(
                            text = s.title,
                            selected = season == s.id,
                            onClick = {
                                season = s.id
                                episode = s.episodes.firstOrNull()?.episodeId ?: ""
                            },
                        )
                    }
                }
                val current = detail.seasons.firstOrNull { it.id == season }
                if (current != null && current.episodes.isNotEmpty()) {
                    Spacer(Modifier.height(18.dp))
                    FoxSectionLabel("Серия", Modifier.padding(horizontal = 20.dp))
                    Spacer(Modifier.height(12.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(current.episodes, key = { it.episodeId }) { e ->
                            FoxChoiceButton(
                                text = e.title,
                                selected = episode == e.episodeId,
                                onClick = { episode = e.episodeId },
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(30.dp))
        }

        FoxDivider()
        Box(
            Modifier
                .fillMaxWidth()
                .background(Bg)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            FoxPrimaryButton(
                onClick = { onPlay(translator, season, episode) },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                text = if (detail.isSeries) "Смотреть серию" else "Смотреть",
                icon = Icons.Default.PlayArrow,
            )
        }
    }
}

@Composable
private fun TranslatorCard(
    translator: Translator,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val premium = translator.premium
    val borderColor = when {
        selected && premium -> PremiumGold
        selected -> Accent
        premium -> PremiumGold.copy(alpha = 0.55f)
        else -> Outline
    }
    val backgroundColor = when {
        selected && premium -> PremiumGold.copy(alpha = 0.10f)
        selected -> SurfaceHigher
        else -> Color.Transparent
    }
    Surface(
        onClick = onClick,
        color = backgroundColor,
        shape = RoundedCornerShape(6.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, borderColor),
    ) {
        Column(
            Modifier
                .widthIn(min = 136.dp, max = 224.dp)
                .padding(horizontal = 14.dp, vertical = 11.dp),
        ) {
            Text(
                translator.name,
                color = if (premium) PremiumGold else TextPrimary,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                when {
                    premium && selected -> "PREMIUM  ·  ВЫБРАНО"
                    premium -> "PREMIUM"
                    selected -> "ВЫБРАНО"
                    else -> "ОЗВУЧКА"
                },
                color = if (premium) PremiumGold else if (selected) TextPrimary else TextFaint,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (premium || selected) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
    }
}
