@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package com.latkovsky.rezka

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.latkovsky.rezka.core.Episode
import com.latkovsky.rezka.core.Quality
import com.latkovsky.rezka.core.Translator
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.io.File

private object PlayerStreamCache {
    @Volatile
    private var instance: Cache? = null

    fun get(context: android.content.Context): Cache = instance ?: synchronized(this) {
        instance ?: SimpleCache(
            File(context.cacheDir, "video-segments"),
            LeastRecentlyUsedCacheEvictor(256L * 1024L * 1024L),
            StandaloneDatabaseProvider(context.applicationContext),
        ).also { instance = it }
    }
}

private const val PLAYER_UA =
    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) " +
        "Chrome/126.0.0.0 Mobile Safari/537.36"

private fun formatPlayerTime(milliseconds: Long): String {
    val totalSeconds = (milliseconds / 1_000).coerceAtLeast(0)
    val seconds = totalSeconds % 60
    val totalMinutes = totalSeconds / 60
    return if (totalMinutes >= 60) {
        "%d:%02d:%02d".format(totalMinutes / 60, totalMinutes % 60, seconds)
    } else {
        "%02d:%02d".format(totalMinutes, seconds)
    }
}

@Composable
private fun PlayerFastIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    modifier: Modifier,
    iconSize: Dp = 34.dp,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

private enum class PlayerMenu {
    QUALITY,
    AUDIO,
    SPEED,
    EPISODE,
}

@Composable
fun PlayerScreen(
    qualities: List<Quality>,
    translators: List<Translator>,
    selectedTranslatorId: String,
    episodes: List<Episode>,
    selectedEpisodeId: String,
    title: String,
    subtitle: String,
    startPositionMs: Long,
    onBack: () -> Unit,
    onSelectTranslator: (String, Long) -> Unit,
    onSelectEpisode: (String) -> Unit,
    onEpisodeCompleted: () -> Unit,
    onSavePosition: (positionMs: Long, durationMs: Long) -> Unit,
) {
    val context = LocalContext.current
    val white = Color.White
    var error by remember { mutableStateOf<String?>(null) }
    var selectedQuality by remember { mutableIntStateOf(0) }
    var activeMenu by remember { mutableStateOf<PlayerMenu?>(null) }
    var showControls by remember { mutableStateOf(true) }
    var controlsLocked by remember { mutableStateOf(false) }
    var selectedSpeed by remember { mutableFloatStateOf(1f) }
    var currentPosition by remember { mutableLongStateOf(startPositionMs) }
    var seekFeedback by remember { mutableStateOf<String?>(null) }
    val currentEpisodeIndex = episodes.indexOfFirst { it.episodeId == selectedEpisodeId }
    val currentTranslator = translators.firstOrNull { it.id == selectedTranslatorId }
    val qualityLabel = qualities.getOrNull(selectedQuality)?.label.orEmpty()
    val episodeLabel = if (episodes.isNotEmpty()) {
        "Серия ${currentEpisodeIndex.coerceAtLeast(0) + 1}"
    } else {
        "Фильм"
    }

    val player = remember {
        val dataSource = DefaultHttpDataSource.Factory()
            .setDefaultRequestProperties(
                mapOf(
                    "Referer" to "https://rezka.fi/",
                    "User-Agent" to PLAYER_UA,
                )
            )
            .setConnectTimeoutMs(20_000)
            .setReadTimeoutMs(20_000)
        val cacheDataSource = CacheDataSource.Factory()
            .setCache(PlayerStreamCache.get(context))
            .setUpstreamDataSourceFactory(DefaultDataSource.Factory(context, dataSource))
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        val mediaSourceFactory = DefaultMediaSourceFactory(cacheDataSource)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri(qualities.first().url))
                playWhenReady = true
                prepare()
            }
    }
    var isPlaying by remember { mutableStateOf(player.isPlaying) }

    var restored by remember { mutableStateOf(false) }
    DisposableEffect(player) {
        var completionReported = false
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isPlaying = player.isPlaying
                if (playbackState == Player.STATE_READY && !restored) {
                    if (startPositionMs > 0 && startPositionMs < player.duration) {
                        player.seekTo(startPositionMs)
                    }
                    restored = true
                } else if (playbackState == Player.STATE_ENDED && !completionReported) {
                    completionReported = true
                    onEpisodeCompleted()
                    nextEpisodeId(episodes, selectedEpisodeId)?.let(onSelectEpisode)
                }
            }

            override fun onPlayerError(playbackError: PlaybackException) {
                error = playbackError.errorCodeName + ": " +
                    (playbackError.cause?.message ?: playbackError.message)
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }
        }
        player.addListener(listener)
        onDispose {
            onSavePosition(player.currentPosition, player.duration.coerceAtLeast(0L))
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(player) {
        var lastPositionSave = 0L
        while (isActive) {
            delay(1_000)
            currentPosition = player.currentPosition
            if (player.isPlaying && player.playbackState == Player.STATE_READY) {
                lastPositionSave += 1_000L
            }
            if (lastPositionSave >= 5_000L) {
                onSavePosition(player.currentPosition, player.duration.coerceAtLeast(0L))
                lastPositionSave = 0L
            }
        }
    }
    LaunchedEffect(seekFeedback) {
        if (seekFeedback != null) {
            delay(900)
            seekFeedback = null
        }
    }
    LaunchedEffect(showControls, isPlaying) {
        if (showControls && isPlaying) {
            delay(3_500)
            showControls = false
        }
    }

    val view = LocalView.current
    DisposableEffect(Unit) {
        val window = (view.context as? Activity)?.window
        val activity = view.context as? Activity
        val previousOrientation = activity?.requestedOrientation
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        view.keepScreenOn = true
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            view.keepScreenOn = false
            if (previousOrientation != null) {
                activity?.requestedOrientation = previousOrientation
            }
        }
    }

    BackHandler(onBack = onBack)

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.player = player
                    useController = false
                    setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
                }
            },
            update = { it.player = player },
            modifier = Modifier.fillMaxSize(),
        )

        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(player) {
                    detectTapGestures(
                        onDoubleTap = { tap ->
                            if (controlsLocked) return@detectTapGestures
                            when {
                                tap.x < size.width * 0.4f -> {
                                    player.seekTo((player.currentPosition - 10_000).coerceAtLeast(0))
                                    seekFeedback = "−10 сек"
                                }
                                tap.x > size.width * 0.6f -> {
                                    val target = player.currentPosition + 10_000
                                    player.seekTo(if (player.duration > 0) minOf(target, player.duration) else target)
                                    seekFeedback = "+10 сек"
                                }
                            }
                        },
                        onTap = {
                            if (!controlsLocked) showControls = !showControls
                        },
                    )
                },
        )

        seekFeedback?.let { feedback ->
            Text(
                feedback,
                color = white,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier
                    .align(if (feedback.startsWith("−")) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 42.dp)
                    .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }

        if (showControls && !controlsLocked) {
            Column(
                Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent),
                        ),
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = white)
                    }
                    SurfaceChip(text = episodeLabel)
                    Spacer(Modifier.width(14.dp))
                    Column(
                        Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            title,
                            color = white,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (subtitle.isNotBlank()) {
                            Text(
                                subtitle,
                                color = white.copy(alpha = 0.68f),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Box {
                        Box(
                            Modifier
                                .border(1.dp, white.copy(alpha = 0.72f), RoundedCornerShape(4.dp))
                                .clickable { activeMenu = PlayerMenu.QUALITY }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                qualityLabel.ifBlank { "HD" },
                                color = white,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        DropdownMenu(
                            expanded = activeMenu == PlayerMenu.QUALITY,
                            onDismissRequest = { activeMenu = null },
                            containerColor = SurfaceDark,
                        ) {
                            qualities.forEachIndexed { index, quality ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            quality.label,
                                            color = white,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    onClick = {
                                        selectedQuality = index
                                        val position = player.currentPosition
                                        player.setMediaItem(MediaItem.fromUri(quality.url), position)
                                        player.prepare()
                                        player.play()
                                        activeMenu = null
                                    },
                                    trailingIcon = {
                                        if (index == selectedQuality) {
                                            Icon(Icons.Default.Check, contentDescription = "Выбрано", tint = white)
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }

            Row(
                Modifier.align(Alignment.Center),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(26.dp),
            ) {
                if (episodes.isNotEmpty()) {
                    PlayerFastIconButton(
                        icon = Icons.Default.SkipPrevious,
                        contentDescription = "Предыдущая серия",
                        tint = if (currentEpisodeIndex > 0) white else white.copy(alpha = 0.3f),
                        modifier = Modifier.size(44.dp),
                        iconSize = 26.dp,
                        onClick = {
                            if (currentEpisodeIndex > 0) {
                                player.pause()
                                onSelectEpisode(episodes[currentEpisodeIndex - 1].episodeId)
                            }
                        },
                    )
                }
                PlayerFastIconButton(
                    icon = Icons.Default.Replay10,
                    contentDescription = "Назад на 10 секунд",
                    tint = white,
                    modifier = Modifier.size(56.dp),
                    iconSize = 38.dp,
                    onClick = {
                        player.seekTo((player.currentPosition - 10_000).coerceAtLeast(0))
                        seekFeedback = "−10 сек"
                    },
                )
                PlayerFastIconButton(
                    icon = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isPlaying) "Пауза" else "Продолжить",
                    tint = white,
                    modifier = Modifier.size(84.dp),
                    iconSize = 62.dp,
                    onClick = { if (isPlaying) player.pause() else player.play() },
                )
                PlayerFastIconButton(
                    icon = Icons.Default.Forward10,
                    contentDescription = "Вперёд на 10 секунд",
                    tint = white,
                    modifier = Modifier.size(56.dp),
                    iconSize = 38.dp,
                    onClick = {
                        val target = player.currentPosition + 10_000
                        player.seekTo(if (player.duration > 0) minOf(target, player.duration) else target)
                        seekFeedback = "+10 сек"
                    },
                )
                if (episodes.isNotEmpty()) {
                    PlayerFastIconButton(
                        icon = Icons.Default.SkipNext,
                        contentDescription = "Следующая серия",
                        tint = if (currentEpisodeIndex >= 0 && currentEpisodeIndex < episodes.lastIndex) {
                            white
                        } else {
                            white.copy(alpha = 0.3f)
                        },
                        modifier = Modifier.size(44.dp),
                        iconSize = 26.dp,
                        onClick = {
                            if (currentEpisodeIndex >= 0 && currentEpisodeIndex < episodes.lastIndex) {
                                player.pause()
                                onSelectEpisode(episodes[currentEpisodeIndex + 1].episodeId)
                            }
                        },
                    )
                }
            }

            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.86f)),
                        ),
                    )
                    .padding(horizontal = 22.dp, vertical = 10.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        formatPlayerTime(currentPosition),
                        color = white,
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Slider(
                        value = currentPosition.toFloat().coerceAtLeast(0f),
                        onValueChange = { currentPosition = it.toLong() },
                        valueRange = 0f..player.duration.coerceAtLeast(1L).toFloat(),
                        onValueChangeFinished = { player.seekTo(currentPosition) },
                        modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                        colors = SliderDefaults.colors(
                            thumbColor = white,
                            activeTrackColor = white,
                            inactiveTrackColor = white.copy(alpha = 0.32f),
                            activeTickColor = Color.Transparent,
                            inactiveTickColor = Color.Transparent,
                        ),
                    )
                    Text(
                        formatPlayerTime(player.duration.coerceAtLeast(0L)),
                        color = white,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlayerMenuButton(
                        label = "Скорость",
                        value = "${selectedSpeed}×",
                        onClick = { activeMenu = PlayerMenu.SPEED },
                    )
                    Box {
                        DropdownMenu(
                            expanded = activeMenu == PlayerMenu.SPEED,
                            onDismissRequest = { activeMenu = null },
                            containerColor = SurfaceDark,
                        ) {
                            listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).forEach { speed ->
                                DropdownMenuItem(
                                    text = { Text("${speed}×", color = white) },
                                    onClick = {
                                        selectedSpeed = speed
                                        player.setPlaybackSpeed(speed)
                                        activeMenu = null
                                    },
                                    trailingIcon = {
                                        if (speed == selectedSpeed) {
                                            Icon(Icons.Default.Check, contentDescription = "Выбрано", tint = white)
                                        }
                                    },
                                )
                            }
                        }
                    }
                    if (translators.isNotEmpty()) {
                        PlayerMenuButton(
                            label = "Озвучка",
                            value = currentTranslator?.name.orEmpty(),
                            valueColor = if (currentTranslator?.premium == true) PremiumGold else white,
                            onClick = { activeMenu = PlayerMenu.AUDIO },
                        )
                        Box {
                            DropdownMenu(
                                expanded = activeMenu == PlayerMenu.AUDIO,
                                onDismissRequest = { activeMenu = null },
                                containerColor = SurfaceDark,
                            ) {
                                translators.forEach { translator ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                translator.name + if (translator.premium) "  ·  PREMIUM" else "",
                                                color = if (translator.premium) PremiumGold else white,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                        onClick = {
                                            if (translator.id != selectedTranslatorId) {
                                                player.pause()
                                                onSelectTranslator(translator.id, player.currentPosition)
                                            }
                                            activeMenu = null
                                        },
                                        trailingIcon = {
                                            if (translator.id == selectedTranslatorId) {
                                                Icon(
                                                    Icons.Default.Check,
                                                    contentDescription = "Выбрано",
                                                    tint = if (translator.premium) PremiumGold else white,
                                                )
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                    if (episodes.isNotEmpty()) {
                        PlayerMenuButton(
                            label = "Серия",
                            value = episodes.getOrNull(currentEpisodeIndex)?.title.orEmpty(),
                            onClick = { activeMenu = PlayerMenu.EPISODE },
                        )
                        Box {
                            DropdownMenu(
                                expanded = activeMenu == PlayerMenu.EPISODE,
                                onDismissRequest = { activeMenu = null },
                                containerColor = SurfaceDark,
                            ) {
                                episodes.forEachIndexed { index, episode ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                episode.title,
                                                color = white,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                        onClick = {
                                            if (episode.episodeId != selectedEpisodeId) {
                                                player.pause()
                                                onSelectEpisode(episode.episodeId)
                                            }
                                            activeMenu = null
                                        },
                                        trailingIcon = {
                                            if (index == currentEpisodeIndex) {
                                                Icon(Icons.Default.Check, contentDescription = "Выбрано", tint = white)
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { controlsLocked = true; showControls = false }) {
                        Icon(Icons.Default.LockOpen, contentDescription = "Заблокировать управление", tint = white)
                    }
                }
            }
        }

        if (controlsLocked) {
            IconButton(
                onClick = { controlsLocked = false; showControls = true },
                modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp),
            ) {
                Icon(Icons.Default.Lock, contentDescription = "Разблокировать управление", tint = white)
            }
        }

        if (error != null) {
            Column(
                Modifier
                    .align(Alignment.Center)
                    .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(6.dp))
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "Не удалось воспроизвести видео",
                    color = white,
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    error ?: "",
                    color = white.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "Проверьте интернет-соединение или попробуйте другое качество.",
                    color = white.copy(alpha = 0.55f),
                    style = MaterialTheme.typography.bodySmall,
                )
                TextButton(
                    onClick = {
                        error = null
                        player.seekTo(currentPosition.coerceAtLeast(0L))
                        player.prepare()
                        player.play()
                    },
                ) {
                    Text("Повторить", color = white)
                }
            }
        }
    }
}

@Composable
private fun SurfaceChip(text: String) {
    Box(
        Modifier
            .border(1.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(
            text,
            color = Color.White,
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.4.sp),
            maxLines = 1,
        )
    }
}

@Composable
private fun PlayerMenuButton(
    label: String,
    value: String,
    onClick: () -> Unit,
    valueColor: Color = Color.White,
) {
    Column(
        Modifier
            .clip(RoundedCornerShape(4.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            label,
            color = Color.White.copy(alpha = 0.55f),
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.3.sp),
            maxLines = 1,
        )
        Text(
            value,
            color = valueColor,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(96.dp),
        )
    }
}
