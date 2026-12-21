package com.latkovsky.rezka

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.latkovsky.rezka.core.Card
import com.latkovsky.rezka.core.Client
import com.latkovsky.rezka.core.CoreException
import com.latkovsky.rezka.core.Episode
import com.latkovsky.rezka.core.MovieDetail
import com.latkovsky.rezka.core.StreamSet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

object Core {
    val client: Client by lazy { Client() }
}

private const val PREFS = "rezka"
private const val RECENT_KEY = "recently_watched"
private const val HOME_CACHE_KEY = "homepage_series"
private const val LAST_DESTINATION_KEY = "last_destination"
private const val LAST_CATEGORY_KEY = "last_catalog_category"
private const val HOME_SCROLL_KEY = "home_scroll"

private sealed interface Screen {
    data object Home : Screen
    data class Detail(val detail: MovieDetail, val resumeItem: WatchedItem? = null) : Screen
    data class Play(val args: PlayerArgs) : Screen
}

data class PlayerArgs(
    val detail: MovieDetail,
    val streams: StreamSet,
    val translatorId: String,
    val seasonId: String,
    val episodeId: String,
    val subtitle: String,
    val startMs: Long,
    val resumeKey: String,
)

private data class WatchedItem(
    val path: String,
    val title: String,
    val poster: String,
    val subtitle: String,
    val watchedAt: Long,
    val translatorId: String,
    val seasonId: String,
    val episodeId: String,
    val positionMs: Long,
)

private data class FavoriteItem(
    val path: String,
    val title: String,
    val poster: String,
    val info: String,
)

private enum class WatchStatus(val title: String) {
    WATCHING("Смотрю"),
    PLANNED("В планах"),
    WATCHED("Просмотрено"),
    DROPPED("Заброшено"),
}

private data class WatchListItem(
    val path: String,
    val title: String,
    val poster: String,
    val info: String,
    val status: WatchStatus,
)

private const val FAVORITES_KEY = "favorites"
private const val WATCH_LIST_KEY = "watch_list"
private const val COMPLETED_SERIES_KEY = "completed_series_episodes"
private const val THEME_KEY = "appearance_theme"
private const val PLAYER_THEME_KEY = "player_color_theme"
private const val ENCRYPTED_COOKIES_KEY = "cookies_encrypted"
private const val SESSION_KEY_ALIAS = "foxrezka_session_key"

private fun loadWatchList(prefs: android.content.SharedPreferences): List<WatchListItem> =
    runCatching {
        val items = JSONArray(prefs.getString(WATCH_LIST_KEY, "[]"))
        buildList {
            for (index in 0 until items.length()) {
                val item = items.optJSONObject(index) ?: continue
                val path = item.optString("path")
                val status = WatchStatus.entries.firstOrNull {
                    it.name == item.optString("status")
                } ?: continue
                if (path.isNotBlank()) {
                    add(
                        WatchListItem(
                            path = path,
                            title = item.optString("title"),
                            poster = item.optString("poster"),
                            info = item.optString("info"),
                            status = status,
                        ),
                    )
                }
            }
        }
    }.getOrDefault(emptyList())

private fun saveWatchList(
    prefs: android.content.SharedPreferences,
    items: List<WatchListItem>,
) {
    val json = JSONArray()
    items.forEach { item ->
        json.put(
            JSONObject()
                .put("path", item.path)
                .put("title", item.title)
                .put("poster", item.poster)
                .put("info", item.info)
                .put("status", item.status.name),
        )
    }
    prefs.edit().putString(WATCH_LIST_KEY, json.toString()).apply()
}

private data class ReleaseUpdate(
    val version: String,
    val downloadUrl: String,
    val fileName: String,
    val sizeBytes: Long,
    val sha256: String,
)

private fun fetchLatestUpdate(currentVersion: String): ReleaseUpdate? {
    val connection = URL("https://api.github.com/repos/Latkovsky/FOXrezka/releases/latest")
        .openConnection() as HttpURLConnection
    connection.requestMethod = "GET"
    connection.connectTimeout = 15_000
    connection.readTimeout = 15_000
    connection.setRequestProperty("Accept", "application/vnd.github+json")
    connection.setRequestProperty("User-Agent", "FOXrezka-Android")
    try {
        check(connection.responseCode in 200..299) {
            "GitHub ответил кодом ${connection.responseCode}"
        }
        val release = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        val version = release.optString("tag_name").removePrefix("v")
        if (version.isBlank() || compareVersionNames(version, currentVersion) <= 0) return null
        val assets = release.optJSONArray("assets") ?: return null
        for (index in 0 until assets.length()) {
            val asset = assets.optJSONObject(index) ?: continue
            val name = asset.optString("name")
            val downloadUrl = asset.optString("browser_download_url")
            val sizeBytes = asset.optLong("size", -1L)
            val digest = asset.optString("digest")
            val uri = runCatching { Uri.parse(downloadUrl) }.getOrNull()
            if (name.endsWith(".apk", ignoreCase = true) &&
                uri?.scheme == "https" && uri.host == "github.com" &&
                sizeBytes in 1..MAX_UPDATE_SIZE_BYTES && digest.matches(Regex("sha256:[0-9a-fA-F]{64}"))
            ) {
                return ReleaseUpdate(version, downloadUrl, name, sizeBytes, digest.substringAfter(':').lowercase())
            }
        }
        error("В последнем релизе GitHub не найден APK")
    } finally {
        connection.disconnect()
    }
}

private fun downloadUpdate(context: Context, update: ReleaseUpdate): File {
    require(update.sizeBytes in 1..MAX_UPDATE_SIZE_BYTES) { "Некорректный размер APK" }
    require(update.sha256.matches(Regex("[0-9a-f]{64}"))) { "Некорректная контрольная сумма APK" }
    val directory = File(context.cacheDir, "updates")
    check(directory.exists() || directory.mkdirs()) { "Не удалось создать каталог обновления" }
    val fileName = update.fileName.substringAfterLast('/').substringAfterLast('\\')
    val apk = File(directory, fileName)
    val temporaryApk = File(directory, "$fileName.part")
    val connection = URL(update.downloadUrl).openConnection() as HttpURLConnection
    connection.connectTimeout = 20_000
    connection.readTimeout = 30_000
    connection.instanceFollowRedirects = true
    connection.setRequestProperty("User-Agent", "FOXrezka-Android")
    try {
        check(connection.responseCode in 200..299) {
            "Не удалось скачать APK: HTTP ${connection.responseCode}"
        }
        val finalUri = connection.url.toURI()
        check(finalUri.scheme == "https" &&
            (finalUri.host == "github.com" || finalUri.host.endsWith(".githubusercontent.com"))
        ) { "GitHub перенаправил загрузку на недоверенный адрес" }
        val digest = MessageDigest.getInstance("SHA-256")
        var downloadedBytes = 0L
        connection.inputStream.buffered().use { input ->
            temporaryApk.outputStream().buffered().use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    downloadedBytes += count
                    check(downloadedBytes <= update.sizeBytes && downloadedBytes <= MAX_UPDATE_SIZE_BYTES) {
                        "Размер APK превышает ожидаемый"
                    }
                    digest.update(buffer, 0, count)
                    output.write(buffer, 0, count)
                }
            }
        }
        check(downloadedBytes == update.sizeBytes) { "Размер скачанного APK не совпадает с релизом" }
        val actualSha256 = digest.digest().joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
        check(actualSha256 == update.sha256) { "Контрольная сумма APK не совпадает с релизом" }
        if (apk.exists()) check(apk.delete()) { "Не удалось заменить старый APK" }
        check(temporaryApk.renameTo(apk)) { "Не удалось сохранить APK обновления" }
        return apk
    } finally {
        temporaryApk.delete()
        connection.disconnect()
    }
}

private const val MAX_UPDATE_SIZE_BYTES = 128L * 1024L * 1024L

private fun installUpdate(context: Context, apk: File) {
    val uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        apk,
    )
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, "application/vnd.android.package-archive")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}

private fun sessionKey(): SecretKey {
    val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    (keyStore.getKey(SESSION_KEY_ALIAS, null) as? SecretKey)?.let { return it }

    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
    generator.init(
        KeyGenParameterSpec.Builder(
            SESSION_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build(),
    )
    return generator.generateKey()
}

private fun encryptSession(value: String): String {
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, sessionKey())
    val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
    return Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
}

private fun decryptSession(value: String): String {
    val payload = Base64.decode(value, Base64.NO_WRAP)
    require(payload.size > 12) { "Повреждённые данные сессии" }
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(
        Cipher.DECRYPT_MODE,
        sessionKey(),
        GCMParameterSpec(128, payload.copyOfRange(0, 12)),
    )
    return cipher.doFinal(payload.copyOfRange(12, payload.size)).toString(Charsets.UTF_8)
}

private fun loadSessionCookies(prefs: android.content.SharedPreferences): String? {
    prefs.getString(ENCRYPTED_COOKIES_KEY, null)?.let { return decryptSession(it) }
    val legacy = prefs.getString("cookies", null)?.takeIf { it.isNotBlank() } ?: return null
    val encrypted = encryptSession(legacy)
    prefs.edit()
        .putString(ENCRYPTED_COOKIES_KEY, encrypted)
        .remove("cookies")
        .apply()
    return legacy
}

private fun loadFavorites(prefs: android.content.SharedPreferences): List<FavoriteItem> =
    runCatching {
        val items = JSONArray(prefs.getString(FAVORITES_KEY, "[]"))
        buildList {
            for (index in 0 until items.length()) {
                val item = items.optJSONObject(index) ?: continue
                val path = item.optString("path")
                if (path.isNotBlank()) {
                    add(
                        FavoriteItem(
                            path = path,
                            title = item.optString("title"),
                            poster = item.optString("poster"),
                            info = item.optString("info"),
                        ),
                    )
                }
            }
        }
    }.getOrDefault(emptyList())

private fun saveFavorites(
    prefs: android.content.SharedPreferences,
    favorites: List<FavoriteItem>,
) {
    val json = JSONArray()
    favorites.forEach { favorite ->
        json.put(
            JSONObject()
                .put("path", favorite.path)
                .put("title", favorite.title)
                .put("poster", favorite.poster)
                .put("info", favorite.info),
        )
    }
    prefs.edit().putString(FAVORITES_KEY, json.toString()).apply()
}

private fun loadRecent(prefs: android.content.SharedPreferences): List<WatchedItem> =
    runCatching {
        val items = JSONArray(prefs.getString(RECENT_KEY, "[]"))
        buildList {
            for (index in 0 until items.length()) {
                val item = items.optJSONObject(index) ?: continue
                val path = item.optString("path")
                if (path.isNotBlank()) {
                    add(
                        WatchedItem(
                            path = path,
                            title = item.optString("title"),
                            poster = item.optString("poster"),
                            subtitle = item.optString("subtitle"),
                            watchedAt = item.optLong("watchedAt"),
                            translatorId = item.optString("translatorId"),
                            seasonId = item.optString("seasonId"),
                            episodeId = item.optString("episodeId"),
                            positionMs = item.optLong("positionMs"),
                        ),
                    )
                }
            }
        }
    }.getOrDefault(emptyList())

private fun saveRecent(prefs: android.content.SharedPreferences, items: List<WatchedItem>) {
    val json = JSONArray()
    items.forEach { item ->
        json.put(
            JSONObject()
                .put("path", item.path)
                .put("title", item.title)
                .put("poster", item.poster)
                .put("subtitle", item.subtitle)
                .put("watchedAt", item.watchedAt)
                .put("translatorId", item.translatorId)
                .put("seasonId", item.seasonId)
                .put("episodeId", item.episodeId)
                .put("positionMs", item.positionMs),
        )
    }
    prefs.edit().putString(RECENT_KEY, json.toString()).apply()
}

private fun loadCachedHomepage(prefs: android.content.SharedPreferences): List<Card> =
    runCatching {
        val items = JSONArray(prefs.getString(HOME_CACHE_KEY, "[]"))
        buildList {
            for (index in 0 until items.length()) {
                val item = items.optJSONObject(index) ?: continue
                val path = item.optString("path")
                if (path.isNotBlank()) {
                    add(
                        Card(
                            id = item.optString("id"),
                            title = item.optString("title"),
                            path = path,
                            poster = item.optString("poster"),
                            info = item.optString("info"),
                            kind = item.optString("kind", "series"),
                        ),
                    )
                }
            }
        }
    }.getOrDefault(emptyList())

private fun saveCachedHomepage(
    prefs: android.content.SharedPreferences,
    cards: List<Card>,
) {
    val json = JSONArray()
    cards.forEach { card ->
        json.put(
            JSONObject()
                .put("id", card.id)
                .put("title", card.title)
                .put("path", card.path)
                .put("poster", card.poster)
                .put("info", card.info)
                .put("kind", card.kind),
        )
    }
    prefs.edit().putString(HOME_CACHE_KEY, json.toString()).apply()
}

private fun resumeKey(path: String, translator: String, season: String, episode: String) =
    "pos:$path|$translator|$season|$episode"

private fun matchingSearchCards(cards: List<Card>, query: String): List<Card> {
    val normalizedQuery = query.lowercase().filter { it.isLetterOrDigit() }
    if (normalizedQuery.isBlank()) return cards
    return cards.filter { card ->
        card.title.lowercase().filter { it.isLetterOrDigit() }.contains(normalizedQuery)
    }
}

private fun Throwable.userMessage(): String = when (this) {
    is CoreException.Auth -> msg
    is CoreException.Network -> msg
    is CoreException.Parse -> msg
    else -> message ?: "Неизвестная ошибка"
}

@Composable
fun App() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()

    var booting by remember { mutableStateOf(true) }
    var loggedIn by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var recent by remember { mutableStateOf(loadRecent(prefs)) }
    var favorites by remember { mutableStateOf(loadFavorites(prefs)) }
    var watchItems by remember { mutableStateOf(loadWatchList(prefs)) }
    var cachedHome by remember { mutableStateOf(loadCachedHomepage(prefs)) }
    var completedSeriesEpisodes by remember {
        mutableStateOf(prefs.getStringSet(COMPLETED_SERIES_KEY, emptySet()).orEmpty().toSet())
    }
    var selectedTheme by remember {
        mutableStateOf(FoxThemeVariant.fromKey(prefs.getString(THEME_KEY, "green")))
    }
    var selectedPlayerTheme by remember {
        mutableStateOf(PlayerColorTheme.fromKey(prefs.getString(PLAYER_THEME_KEY, "neutral")))
    }
    var selectedDestination by rememberSaveable {
        mutableIntStateOf(prefs.getInt(LAST_DESTINATION_KEY, 0).coerceIn(0, 3))
    }
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var availableUpdate by remember { mutableStateOf<ReleaseUpdate?>(null) }
    var downloadedUpdateApk by remember { mutableStateOf<File?>(null) }
    var updateActionRunning by remember { mutableStateOf(false) }
    var updateMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        setFoxTheme(selectedTheme)
    }

    LaunchedEffect(Unit) {
        val savedCookies = withContext(Dispatchers.IO) {
            runCatching { loadSessionCookies(prefs) }
        }
        if (savedCookies.isFailure) {
            withContext(Dispatchers.IO) { Core.client.logout() }
            prefs.edit().remove("cookies").remove(ENCRYPTED_COOKIES_KEY).apply()
            error = "Не удалось расшифровать сохранённую сессию. Войдите снова."
        } else if (savedCookies.getOrNull() != null) {
            val profile = withContext(Dispatchers.IO) {
                runCatching {
                    Core.client.importCookies(savedCookies.getOrNull().orEmpty())
                    Core.client.profile()
                }
            }
            profile.onSuccess { restoredProfile ->
                if (restoredProfile.loggedIn) {
                    loggedIn = true
                    email = restoredProfile.email
                } else {
                    withContext(Dispatchers.IO) { Core.client.logout() }
                    prefs.edit().remove("cookies").remove(ENCRYPTED_COOKIES_KEY).apply()
                }
            }.onFailure {
                // Keep valid encrypted cookies when the site is temporarily unreachable.
                withContext(Dispatchers.IO) { Core.client.logout() }
                error = "Не удалось проверить сохранённую сессию. Проверьте соединение и попробуйте войти снова."
            }
        }
        booting = false
    }

    LaunchedEffect(Unit) {
        val result = withContext(Dispatchers.IO) {
            runCatching { fetchLatestUpdate(BuildConfig.VERSION_NAME) }
        }
        result.onSuccess { release ->
            if (release != null) availableUpdate = release
        }.onFailure {
            updateMessage = "Не удалось автоматически проверить обновления: ${it.message}"
        }
    }

    fun persistSession(profileEmail: String) {
        email = profileEmail
        loggedIn = true
        scope.launch(Dispatchers.IO) {
            val result = runCatching {
                val cookies = Core.client.exportCookies()
                require(cookies.isNotBlank()) { "Пустая сессия" }
                prefs.edit().putString(ENCRYPTED_COOKIES_KEY, encryptSession(cookies)).apply()
                prefs.edit().remove("cookies").apply()
            }
            if (result.isFailure) {
                withContext(Dispatchers.Main) {
                    error = "Не удалось безопасно сохранить сессию."
                }
            }
        }
    }

    fun openDetail(path: String, resumeItem: WatchedItem? = null) {
        busy = true
        error = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { Core.client.open(path) }
            }
            busy = false
            result
                .onSuccess { screen = Screen.Detail(it, resumeItem) }
                .onFailure { error = it.userMessage() }
        }
    }

    fun setWatchStatus(detail: MovieDetail, status: WatchStatus?) {
        if (status == null) {
            watchItems = watchItems.filterNot { it.path == detail.path }
            saveWatchList(prefs, watchItems)
            return
        }
        val item = WatchListItem(
            path = detail.path,
            title = detail.title,
            poster = detail.poster,
            info = detail.info,
            status = status,
        )
        watchItems = listOf(item) + watchItems.filterNot { it.path == detail.path }
        saveWatchList(prefs, watchItems)
    }

    fun startPlayback(
        detail: MovieDetail,
        translatorId: String,
        seasonId: String,
        episodeId: String,
        startAtMs: Long? = null,
    ) {
        busy = true
        error = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    Core.client.streams(detail, translatorId, seasonId, episodeId)
                }
            }
            busy = false
            result
                .onSuccess { streams ->
                    if (watchItems.none { it.path == detail.path }) {
                        setWatchStatus(detail, WatchStatus.WATCHING)
                    }
                    val best = streams.qualities.firstOrNull()
                    if (best == null) {
                        error = "Не удалось найти видео"
                        return@onSuccess
                    }
                    val key = resumeKey(detail.path, translatorId, seasonId, episodeId)
                    val subtitle = buildSubtitle(detail, translatorId, seasonId, episodeId)
                    recent = (
                        listOf(
                            WatchedItem(
                                path = detail.path,
                                title = detail.title,
                                poster = detail.poster,
                                subtitle = subtitle,
                                watchedAt = System.currentTimeMillis(),
                                translatorId = translatorId,
                                seasonId = seasonId,
                                episodeId = episodeId,
                                positionMs = startAtMs ?: prefs.getLong(key, 0L),
                            ),
                        ) + recent.filterNot { it.path == detail.path }
                    ).take(30)
                    saveRecent(prefs, recent)
                    screen = Screen.Play(
                        PlayerArgs(
                            detail = detail,
                            streams = streams,
                            translatorId = translatorId,
                            seasonId = seasonId,
                            episodeId = episodeId,
                            subtitle = subtitle,
                            startMs = startAtMs ?: prefs.getLong(key, 0L),
                            resumeKey = key,
                        )
                    )
                }
                .onFailure { error = it.userMessage() }
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize()) {
            LiquidGlassBackground(Modifier.fillMaxSize())
            when {
                booting -> SplashScreen()

                !loggedIn -> LoginScreen(
                    loading = busy,
                    errorText = error,
                    onSubmit = { loginEmail, password ->
                        busy = true
                        error = null
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                runCatching { Core.client.login(loginEmail, password) }
                            }
                            busy = false
                            result
                                .onSuccess { profile ->
                                    if (profile.loggedIn) {
                                        persistSession(profile.email.ifBlank { loginEmail })
                                    } else {
                                        error = "Не удалось войти"
                                    }
                                }
                                .onFailure { error = it.userMessage() }
                        }
                    },
                )

                else -> when (val current = screen) {
                    is Screen.Home -> HomeScreen(
                        email = email,
                        recent = recent,
                        favorites = favorites,
                        watchItems = watchItems,
                        playerTheme = selectedPlayerTheme,
                        onPlayerThemeChange = { playerTheme ->
                            selectedPlayerTheme = playerTheme
                            prefs.edit().putString(PLAYER_THEME_KEY, playerTheme.key).apply()
                        },
                        onWatchStatusChange = { path, status ->
                            val item = watchItems.firstOrNull { it.path == path }
                                    if (status == null) {
                                        watchItems = watchItems.filterNot { it.path == path }
                                    } else if (item != null) {
                                        watchItems = watchItems.map {
                                            if (it.path == path) it.copy(status = status) else it
                                        }
                                    }
                                    saveWatchList(prefs, watchItems)
                                },
                        themeVariant = selectedTheme,
                        onThemeChange = { variant ->
                            selectedTheme = variant
                            setFoxTheme(variant)
                            prefs.edit().putString(THEME_KEY, variant.key).apply()
                        },
                        cachedHome = cachedHome,
                        onHomeCardsUpdated = { cachedHome = it },
                        prefs = prefs,
                        selectedDestination = selectedDestination,
                        onDestinationSelected = {
                            selectedDestination = it
                            prefs.edit().putInt(LAST_DESTINATION_KEY, it).apply()
                        },
                        onContinue = { watched -> openDetail(watched.path, watched) },
                        onLogout = {
                            Core.client.logout()
                            prefs.edit().remove("cookies").remove(ENCRYPTED_COOKIES_KEY).apply()
                            loggedIn = false
                            screen = Screen.Home
                        },
                        onOpen = ::openDetail,
                    )

                    is Screen.Detail -> DetailScreen(
                        detail = current.detail,
                        prefs = prefs,
                        resumeItem = current.resumeItem,
                        watchStatus = watchItems.firstOrNull { it.path == current.detail.path }?.status,
                        isFavorite = favorites.any { it.path == current.detail.path },
                        busy = busy,
                        onBack = { screen = Screen.Home },
                        onToggleFavorite = {
                            val detail = current.detail
                            val existing = favorites.firstOrNull { it.path == detail.path }
                            favorites = if (existing == null) {
                                listOf(
                                    FavoriteItem(
                                        path = detail.path,
                                        title = detail.title,
                                        poster = detail.poster,
                                        info = detail.info,
                                    ),
                                ) + favorites
                            } else {
                                favorites.filterNot { it.path == detail.path }
                            }
                            saveFavorites(prefs, favorites)
                        },
                        onWatchStatusChange = { status -> setWatchStatus(current.detail, status) },
                        onPlay = { translatorId, seasonId, episodeId ->
                            startPlayback(current.detail, translatorId, seasonId, episodeId)
                        },
                    )

                    is Screen.Play -> {
                        val args = current.args
                        key(args.resumeKey, args.startMs, args.streams.qualities.firstOrNull()?.url) {
                            PlayerScreen(
                                qualities = args.streams.qualities,
                                translators = args.detail.translators.filterNot { it.premium },
                                selectedTranslatorId = args.translatorId,
                                playerTheme = selectedPlayerTheme,
                                episodes = args.detail.seasons
                                    .firstOrNull { it.id == args.seasonId }
                                    ?.episodes
                                    .orEmpty(),
                                selectedEpisodeId = args.episodeId,
                                title = args.detail.title,
                                subtitle = args.subtitle,
                                startPositionMs = args.startMs,
                                onBack = { screen = Screen.Detail(args.detail) },
                                onSelectTranslator = { translatorId, position ->
                                    startPlayback(
                                        args.detail,
                                        translatorId,
                                        args.seasonId,
                                        args.episodeId,
                                        position,
                                    )
                                },
                                onSelectEpisode = { episodeId ->
                                    startPlayback(
                                        args.detail,
                                        args.translatorId,
                                        args.seasonId,
                                        episodeId,
                                    )
                                },
                                onEpisodeCompleted = {
                                    if (args.detail.isSeries) {
                                        val key = "${args.detail.path}|${args.seasonId}|${args.episodeId}"
                                        completedSeriesEpisodes = completedSeriesEpisodes + key
                                        prefs.edit()
                                            .putStringSet(COMPLETED_SERIES_KEY, completedSeriesEpisodes)
                                            .apply()
                                    }
                                },
                                onSavePosition = { ms, durationMs ->
                                    prefs.edit().putLong(args.resumeKey, ms).apply()
                                    prefs.edit()
                                        .putLong("duration:${args.resumeKey.removePrefix("pos:")}", durationMs)
                                        .apply()
                                    recent = recent.map { item ->
                                        if (item.path == args.detail.path &&
                                            item.translatorId == args.translatorId &&
                                            item.seasonId == args.seasonId &&
                                            item.episodeId == args.episodeId
                                        ) {
                                            item.copy(positionMs = ms, watchedAt = System.currentTimeMillis())
                                        } else {
                                            item
                                        }
                                    }
                                    saveRecent(prefs, recent)
                                },
                            )
                        }
                    }
                }
            }

            if (busy) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = Accent)
                }
            }

            error?.let { message ->
                if (loggedIn) {
                    AlertDialog(
                        onDismissRequest = { error = null },
                        confirmButton = {
                            TextButton(onClick = { error = null }) { Text("Ок") }
                        },
                        title = { Text("Ошибка") },
                        text = { Text(message) },
                    )
                }
            }

            availableUpdate?.let { release ->
                AlertDialog(
                    onDismissRequest = {
                        availableUpdate = null
                        updateMessage = null
                    },
                    title = { Text("Доступно обновление FOXrezka ${release.version}") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                if (downloadedUpdateApk == null) {
                                    "Новая версия уже доступна. Скачать и установить её сейчас?"
                                } else {
                                    updateMessage ?: "Обновление скачано. Можно установить его."
                                },
                            )
                            updateMessage?.let {
                                Text(it, color = TextDim, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(
                            enabled = !updateActionRunning,
                            onClick = {
                                scope.launch {
                                    updateActionRunning = true
                                    if (downloadedUpdateApk == null) {
                                        val result = withContext(Dispatchers.IO) {
                                            runCatching { downloadUpdate(context, release) }
                                        }
                                        result.onSuccess { apk ->
                                            downloadedUpdateApk = apk
                                            updateMessage = "Обновление скачано."
                                        }.onFailure {
                                            updateMessage = "Не удалось скачать обновление: ${it.message}"
                                        }
                                    }
                                    val apk = downloadedUpdateApk
                                    if (apk != null) {
                                        if (context.packageManager.canRequestPackageInstalls()) {
                                            runCatching { installUpdate(context, apk) }
                                                .onSuccess {
                                                    availableUpdate = null
                                                    updateMessage = null
                                                }
                                                .onFailure {
                                                    updateMessage = "Не удалось открыть установщик: ${it.message}"
                                                }
                                        } else {
                                            updateMessage = "Разрешите установку из этого источника в настройках Android, затем нажмите «Установить»."
                                            runCatching {
                                                context.startActivity(
                                                    Intent(
                                                        AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                                        Uri.parse("package:${context.packageName}"),
                                                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                                )
                                            }.onFailure {
                                                updateMessage = "Не удалось открыть настройки установки: ${it.message}"
                                            }
                                        }
                                    }
                                    updateActionRunning = false
                                }
                            },
                        ) {
                            Text(
                                when {
                                    updateActionRunning -> "Подождите…"
                                    downloadedUpdateApk != null -> "Установить"
                                    else -> "Скачать и установить"
                                },
                            )
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = {
                                availableUpdate = null
                                updateMessage = null
                            },
                        ) {
                            Text("Позже")
                        }
                    },
                )
            }
        }
    }
}

private fun buildSubtitle(
    detail: MovieDetail,
    translatorId: String,
    seasonId: String,
    episodeId: String,
): String {
    val parts = mutableListOf<String>()
    if (detail.isSeries) {
        detail.seasons.firstOrNull { it.id == seasonId }?.let { season ->
            parts += season.title
            season.episodes.firstOrNull { it.episodeId == episodeId }?.let {
                parts += it.title
            }
        }
    }
    detail.translators.firstOrNull { it.id == translatorId }?.let {
        parts += it.name
    }
    return parts.joinToString(" • ")
}

@Composable
private fun SplashScreen() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            AsyncImage(
                model = R.drawable.foxrezka_logo,
                contentDescription = "FOXrezka",
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(width = 250.dp, height = 240.dp),
            )
            Spacer(Modifier.height(16.dp))
            CircularProgressIndicator(color = Accent, strokeWidth = 2.dp)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LoginScreen(
    loading: Boolean,
    errorText: String?,
    onSubmit: (String, String) -> Unit,
) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GlassPanel(Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp)) {
            Column(
                Modifier.fillMaxWidth().padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            )
            {
                AsyncImage(
                    model = R.drawable.foxrezka_logo,
                    contentDescription = "FOXrezka",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(width = 220.dp, height = 190.dp),
                )
                Text(
                    "Кино без лишнего",
                    color = TextDim,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(24.dp))

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Email") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Пароль") },
                    singleLine = true,
                    visualTransformation = if (passwordVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = null,
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                if (errorText != null) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        errorText,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                Spacer(Modifier.height(24.dp))
                Button(
                    onClick = { onSubmit(email.trim(), password) },
                    enabled = !loading && email.isNotBlank() && password.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    if (loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = Color.White,
                        )
                    } else {
                        Text("Войти", fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "Вход в аккаунт rezka.fi",
                    color = TextDim,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeScreen(
    email: String,
    recent: List<WatchedItem>,
    favorites: List<FavoriteItem>,
    watchItems: List<WatchListItem>,
    playerTheme: PlayerColorTheme,
    onPlayerThemeChange: (PlayerColorTheme) -> Unit,
    onWatchStatusChange: (String, WatchStatus?) -> Unit,
    themeVariant: FoxThemeVariant,
    onThemeChange: (FoxThemeVariant) -> Unit,
    cachedHome: List<Card>,
    onHomeCardsUpdated: (List<Card>) -> Unit,
    prefs: android.content.SharedPreferences,
    selectedDestination: Int,
    onDestinationSelected: (Int) -> Unit,
    onContinue: (WatchedItem) -> Unit,
    onLogout: () -> Unit,
    onOpen: (String) -> Unit,
) {
    val kinds = listOf("films", "series", "cartoons", "anime", "doramas")
    val categoryTitles = listOf("Фильмы", "Сериалы", "Мультфильмы", "Аниме", "Дорамы")
    val categoryIcons = listOf(
        Icons.Default.Movie,
        Icons.Default.Tv,
        Icons.Default.ChildCare,
        Icons.Default.AutoAwesome,
        Icons.Default.Public,
    )
    val destinationTitles = listOf("Главная", "Каталог", "Профиль", "Настройки")
    var category by rememberSaveable {
        mutableIntStateOf(prefs.getInt(LAST_CATEGORY_KEY, 0).coerceIn(0, kinds.lastIndex))
    }
    var homeQuery by remember { mutableStateOf("") }
    var catalogQuery by remember { mutableStateOf("") }
    var showRecentHistory by rememberSaveable { mutableStateOf(false) }
    var selectedWatchStatusName by rememberSaveable {
        mutableStateOf(WatchStatus.WATCHING.name)
    }
    val statusTabBounds = remember { mutableStateMapOf<WatchStatus, Rect>() }
    var draggedWatchPath by remember { mutableStateOf<String?>(null) }
    var dragPosition by remember { mutableStateOf<Offset?>(null) }
    var homeCards by remember { mutableStateOf(cachedHome) }
    var catalogCards by remember { mutableStateOf<List<Card>>(emptyList()) }
    var homeLoading by remember { mutableStateOf(cachedHome.isEmpty()) }
    var homeLoadingMore by remember { mutableStateOf(false) }
    var homeHasMore by remember { mutableStateOf(true) }
    var homeMoreError by remember { mutableStateOf(false) }
    var homePage by remember { mutableIntStateOf(2) }
    var homeRetry by remember { mutableIntStateOf(0) }
    var catalogLoading by remember { mutableStateOf(false) }
    var catalogLoadingMore by remember { mutableStateOf(false) }
    var catalogHasMore by remember { mutableStateOf(false) }
    var catalogMoreError by remember { mutableStateOf(false) }
    var catalogPage by remember { mutableIntStateOf(2) }
    var catalogRetry by remember { mutableIntStateOf(0) }
    var homeError by remember { mutableStateOf<String?>(null) }
    var catalogError by remember { mutableStateOf<String?>(null) }
    var homeRefresh by remember { mutableIntStateOf(0) }
    var catalogRefresh by remember { mutableIntStateOf(0) }
    val homeGridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = prefs.getInt("${HOME_SCROLL_KEY}_index", 0),
        initialFirstVisibleItemScrollOffset = prefs.getInt("${HOME_SCROLL_KEY}_offset", 0),
    )
    val catalogScrollKey = "catalog_scroll_${kinds[category]}"
    val catalogGridState = key(category, catalogQuery) {
        rememberLazyGridState(
            initialFirstVisibleItemIndex = if (catalogQuery.isBlank()) {
                prefs.getInt("${catalogScrollKey}_index", 0)
            } else {
                0
            },
            initialFirstVisibleItemScrollOffset = if (catalogQuery.isBlank()) {
                prefs.getInt("${catalogScrollKey}_offset", 0)
            } else {
                0
            },
        )
    }

    LaunchedEffect(homeGridState) {
        snapshotFlow {
            homeGridState.firstVisibleItemIndex to homeGridState.firstVisibleItemScrollOffset
        }.distinctUntilChanged().collect { (index, offset) ->
            prefs.edit()
                .putInt("${HOME_SCROLL_KEY}_index", index)
                .putInt("${HOME_SCROLL_KEY}_offset", offset)
                .apply()
        }
    }

    LaunchedEffect(catalogGridState, catalogScrollKey, catalogQuery) {
        if (catalogQuery.isBlank()) {
            snapshotFlow {
                catalogGridState.firstVisibleItemIndex to catalogGridState.firstVisibleItemScrollOffset
            }.distinctUntilChanged().collect { (index, offset) ->
                prefs.edit()
                    .putInt("${catalogScrollKey}_index", index)
                    .putInt("${catalogScrollKey}_offset", offset)
                    .apply()
            }
        }
    }

    LaunchedEffect(selectedDestination) {
        if (selectedDestination != 2) showRecentHistory = false
    }

    BackHandler(enabled = selectedDestination == 2 && showRecentHistory) {
        showRecentHistory = false
    }

    LaunchedEffect(homeRefresh) {
        homeLoading = homeCards.isEmpty()
        homeHasMore = false
        homeError = null
        val result = withContext(Dispatchers.IO) {
            runCatching { Core.client.homepagePage(1u) }
        }
        result
            .onSuccess {
                homeCards = it
                homePage = 2
                homeHasMore = it.isNotEmpty()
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
        homeHasMore,
        homeLoading,
        homeMoreError,
        homePage,
        homeRetry,
        homeQuery,
    ) {
        if (selectedDestination != 0 || homeQuery.isNotBlank() || !homeHasMore ||
            homeLoading || homeLoadingMore || homeMoreError
        ) {
            return@LaunchedEffect
        }
        snapshotFlow { homeGridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .collectLatest { lastVisible ->
                if (homeCards.isNotEmpty() && lastVisible >= homeCards.size - 5) {
                    homeLoadingMore = true
                    val page = homePage
                    val result = withContext(Dispatchers.IO) {
                        runCatching { Core.client.homepagePage(page.toUInt()) }
                    }
                    result
                        .onSuccess { next ->
                            val merged = (homeCards + next).distinctBy { it.path }
                            homeHasMore = next.isNotEmpty() && merged.size > homeCards.size
                            if (merged.size > homeCards.size) {
                                homeCards = merged
                                homePage = page + 1
                                onHomeCardsUpdated(merged)
                                saveCachedHomepage(prefs, merged)
                            }
                        }
                        .onFailure { homeMoreError = true }
                    homeLoadingMore = false
                }
            }
    }

    LaunchedEffect(selectedDestination, category, catalogQuery, catalogRefresh) {
        if (selectedDestination != 1) return@LaunchedEffect
        if (catalogQuery.isNotBlank()) delay(500)
        catalogLoading = true
        catalogHasMore = false
        catalogMoreError = false
        catalogPage = 2
        catalogError = null
        val result = withContext(Dispatchers.IO) {
            runCatching {
                if (catalogQuery.isBlank()) Core.client.categoryPage(kinds[category], 1u)
                else Core.client.searchPage(catalogQuery, 1u)
            }
        }
        result
            .onSuccess { page ->
                catalogCards = matchingSearchCards(page, catalogQuery)
                catalogHasMore = page.isNotEmpty()
            }
            .onFailure {
                catalogError = it.userMessage()
                catalogCards = emptyList()
            }
        catalogLoading = false
    }

    LaunchedEffect(
        selectedDestination,
        category,
        catalogQuery,
        catalogCards.size,
        catalogHasMore,
        catalogLoading,
        catalogMoreError,
        catalogPage,
        catalogRetry,
    ) {
        if (selectedDestination != 1 || catalogLoading || catalogLoadingMore ||
            !catalogHasMore || catalogMoreError || catalogCards.isEmpty()
        ) {
            return@LaunchedEffect
        }
        snapshotFlow { catalogGridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .collectLatest { lastVisible ->
                if (lastVisible >= catalogCards.size - 5) {
                    catalogLoadingMore = true
                    val page = catalogPage
                    val result = withContext(Dispatchers.IO) {
                        runCatching {
                            if (catalogQuery.isBlank()) Core.client.categoryPage(kinds[category], page.toUInt())
                            else Core.client.searchPage(catalogQuery, page.toUInt())
                        }
                    }
                    result
                        .onSuccess { rawNext ->
                            val next = matchingSearchCards(rawNext, catalogQuery)
                            val merged = (catalogCards + next).distinctBy { it.path }
                            catalogHasMore = rawNext.isNotEmpty() && merged.size > catalogCards.size
                            if (merged.size > catalogCards.size) {
                                catalogCards = merged
                                catalogPage = page + 1
                            }
                        }
                        .onFailure { catalogMoreError = true }
                    catalogLoadingMore = false
                }
            }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        GlassPanel(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            shape = RoundedCornerShape(24.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "FOXrezka",
                    fontSize = 25.sp,
                    fontWeight = FontWeight.Black,
                    color = Accent,
                )
                Spacer(Modifier.weight(1f))
                Text(destinationTitles[selectedDestination], color = TextDim, style = MaterialTheme.typography.labelLarge)
            }
        }

        if (selectedDestination == 0) {
            OutlinedTextField(
                value = homeQuery,
                onValueChange = { homeQuery = it },
                placeholder = { Text("Поиск фильмов и сериалов") },
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (homeQuery.isNotEmpty()) {
                        IconButton(onClick = { homeQuery = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Очистить")
                        }
                    }
                },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }

        when (selectedDestination) {
            0 -> {
                Text(
                    if (homeQuery.isBlank()) "Подборка" else "Результаты поиска",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 18.dp, top = 12.dp, bottom = 4.dp),
                )
                if (homeQuery.isBlank() && homeError != null && homeCards.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Не удалось обновить подборку. Показаны сохранённые данные.",
                            color = TextDim,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { homeRefresh++ }) { Text("Повторить") }
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        homeLoading && homeCards.isEmpty() -> CircularProgressIndicator(
                            color = Accent,
                            modifier = Modifier.align(Alignment.Center),
                        )

                        homeError != null && homeCards.isEmpty() -> Column(
                            Modifier.align(Alignment.Center).padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(homeError.orEmpty(), color = TextDim)
                            TextButton(onClick = { homeRefresh++ }) { Text("Повторить") }
                        }

                        homeCards.isEmpty() -> Text(
                            "На главной Rezka пока нет подборки для показа",
                            color = TextDim,
                            modifier = Modifier.align(Alignment.Center).padding(24.dp),
                        )

                        else -> LazyVerticalGrid(
                            state = homeGridState,
                            columns = GridCells.Adaptive(minSize = 108.dp),
                            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            items(homeCards, key = { it.path }) { card ->
                                PosterCard(card = card, onClick = { onOpen(card.path) })
                            }
                        }
                    }
                    if (homeLoadingMore) {
                        CircularProgressIndicator(
                            color = Accent,
                            modifier = Modifier.align(Alignment.BottomCenter).padding(10.dp).size(28.dp),
                            strokeWidth = 3.dp,
                        )
                    } else if (homeMoreError) {
                        TextButton(
                            onClick = {
                                homeMoreError = false
                                homeRetry++
                            },
                            modifier = Modifier.align(Alignment.BottomCenter),
                        ) {
                            Text("Не удалось загрузить. Повторить")
                        }
                    }
                }
            }

            1 -> {
                Text(
                    "Каталог",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 18.dp, top = 8.dp, bottom = 4.dp),
                )
                OutlinedTextField(
                    value = catalogQuery,
                    onValueChange = { catalogQuery = it },
                    placeholder = { Text("Поиск в каталоге") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (catalogQuery.isNotEmpty()) {
                            IconButton(onClick = { catalogQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Очистить")
                            }
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(categoryTitles.size) { index ->
                        val title = categoryTitles[index]
                        Surface(
                            onClick = {
                                category = index
                                prefs.edit().putInt(LAST_CATEGORY_KEY, index).apply()
                                catalogQuery = ""
                            },
                            color = if (category == index) Accent.copy(alpha = 0.18f) else SurfaceDark,
                            shape = RoundedCornerShape(14.dp),
                            border = androidx.compose.foundation.BorderStroke(
                                width = 1.dp,
                                color = if (category == index) Accent else SurfaceHigher,
                            ),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                Icon(
                                    categoryIcons[index],
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    title,
                                    fontWeight = if (category == index) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (category == index) Accent else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }

                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        catalogLoading -> CircularProgressIndicator(
                            color = Accent,
                            modifier = Modifier.align(Alignment.Center),
                        )

                        catalogError != null -> Column(
                            Modifier.align(Alignment.Center).padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(catalogError.orEmpty(), color = TextDim)
                            Spacer(Modifier.height(12.dp))
                            Button(onClick = { catalogRefresh++ }) {
                                Icon(Icons.Default.Refresh, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Повторить")
                            }
                        }

                        catalogCards.isEmpty() -> Text(
                            if (catalogQuery.isBlank()) "Пока ничего нет" else "Ничего не найдено",
                            color = TextDim,
                            modifier = Modifier.align(Alignment.Center),
                        )

                        else -> LazyVerticalGrid(
                            state = catalogGridState,
                            columns = GridCells.Adaptive(minSize = 108.dp),
                            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            items(catalogCards, key = { it.path }) { card ->
                                PosterCard(card = card, onClick = { onOpen(card.path) })
                            }
                        }
                    }
                    if (catalogLoadingMore) {
                        CircularProgressIndicator(
                            color = Accent,
                            modifier = Modifier.align(Alignment.BottomCenter).padding(10.dp).size(28.dp),
                            strokeWidth = 3.dp,
                        )
                    } else if (catalogMoreError) {
                        TextButton(
                            onClick = {
                                catalogMoreError = false
                                catalogRetry++
                            },
                            modifier = Modifier.align(Alignment.BottomCenter),
                        ) {
                            Text("Не удалось загрузить. Повторить")
                        }
                    }
                }
            }

            2 -> if (showRecentHistory) {
                Column(Modifier.weight(1f).fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { showRecentHistory = false }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                        }
                        Text(
                            "Смотрели недавно",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    if (recent.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("Здесь появятся фильмы и серии, которые вы запустите.", color = TextDim)
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(recent, key = { it.path }) { watched ->
                                Surface(
                                    onClick = { onOpen(watched.path) },
                                    color = SurfaceDark,
                                    shape = RoundedCornerShape(18.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        AsyncImage(
                                            model = watched.poster,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(width = 58.dp, height = 82.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(SurfaceHigher),
                                        )
                                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                                            Text(watched.title, fontWeight = FontWeight.SemiBold, maxLines = 2)
                                            if (watched.subtitle.isNotBlank()) {
                                                Spacer(Modifier.height(4.dp))
                                                Text(
                                                    watched.subtitle,
                                                    color = TextDim,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    maxLines = 2,
                                                )
                                            }
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                java.text.DateFormat.getDateTimeInstance(
                                                    java.text.DateFormat.MEDIUM,
                                                    java.text.DateFormat.SHORT,
                                                ).format(java.util.Date(watched.watchedAt)),
                                                color = TextDim,
                                                style = MaterialTheme.typography.labelSmall,
                                            )
                                        }
                                        Icon(Icons.Default.PlayArrow, contentDescription = "Открыть", tint = Accent)
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item(key = "profile") {
                        Surface(
                            color = SurfaceDark,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    email.take(1).uppercase(),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 20.sp,
                                    modifier = Modifier
                                        .background(Accent, RoundedCornerShape(14.dp))
                                        .padding(horizontal = 16.dp, vertical = 11.dp),
                                )
                                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                                    Text(email, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text("FOXrezka", color = TextDim, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }

                    if (recent.any { it.positionMs > 0 }) {
                        item(key = "continue-watching") {
                            ContinueWatchingSection(
                                recent = recent,
                                prefs = prefs,
                                onContinue = onContinue,
                            )
                        }
                    }

                    item(key = "recent-entry") {
                        Surface(
                            onClick = { showRecentHistory = true },
                            color = SurfaceDark,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 15.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("Смотрели недавно", fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "${recent.size} фильмов и сериалов",
                                        color = TextDim,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(20.dp))
                            }
                        }
                    }

                    item(key = "watch-list-title") {
                        Text(
                            "Мои списки",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    item(key = "watch-list-tabs") {
                        ScrollableTabRow(
                            selectedTabIndex = WatchStatus.entries.indexOfFirst {
                                it.name == selectedWatchStatusName
                            }.coerceAtLeast(0),
                            containerColor = Color.Transparent,
                            contentColor = Accent,
                            edgePadding = 0.dp,
                        ) {
                            WatchStatus.entries.forEach { status ->
                                val count = watchItems.count { it.status == status }
                                Tab(
                                    selected = selectedWatchStatusName == status.name,
                                    onClick = { selectedWatchStatusName = status.name },
                                    modifier = Modifier.onGloballyPositioned {
                                        statusTabBounds[status] = it.boundsInRoot()
                                    },
                                    text = {
                                        Text("${status.title} ($count)", maxLines = 1)
                                    },
                                )
                            }
                        }
                    }
                    val selectedWatchStatus = WatchStatus.entries.first {
                        it.name == selectedWatchStatusName
                    }
                    val statusItems = watchItems.filter { it.status == selectedWatchStatus }
                    if (statusItems.isEmpty()) {
                        item(key = "watch-list-empty") {
                            Text(
                                "Здесь появятся выбранные фильмы и сериалы. Удерживайте карточку и перетащите её на другой статус.",
                                color = TextDim,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        }
                    } else {
                        items(statusItems, key = { "watch:${it.path}" }) { item ->
                            var itemCoordinates by remember(item.path) {
                                mutableStateOf<LayoutCoordinates?>(null)
                            }
                            Surface(
                                onClick = { onOpen(item.path) },
                                color = if (draggedWatchPath == item.path) SurfaceHigher else SurfaceDark,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onGloballyPositioned { itemCoordinates = it }
                                    .pointerInput(item.path) {
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = { local ->
                                                draggedWatchPath = item.path
                                                dragPosition = itemCoordinates?.localToRoot(local)
                                            },
                                            onDrag = { change, _ ->
                                                dragPosition = itemCoordinates?.localToRoot(change.position)
                                                change.consume()
                                            },
                                            onDragEnd = {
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
                                        )
                                    },
                            ) {
                                Row(
                                    Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    AsyncImage(
                                        model = item.poster,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(width = 48.dp, height = 68.dp)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(SurfaceHigher),
                                    )
                                    Column(Modifier.padding(start = 11.dp).weight(1f)) {
                                        Text(item.title, fontWeight = FontWeight.SemiBold, maxLines = 2)
                                        Text(
                                            item.info,
                                            color = TextDim,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 2,
                                        )
                                    }
                                    Text("Перетащить", color = TextDim, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }

                    item(key = "favorites-title") {
                        Text(
                            "Избранное",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    if (favorites.isEmpty()) {
                        item(key = "favorites-empty") {
                            Surface(
                                color = SurfaceDark,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    "Добавляйте фильмы и сериалы в избранное со страницы описания.",
                                    color = TextDim,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        }
                    } else {
                        items(favorites, key = { "favorite:${it.path}" }) { favorite ->
                            Surface(
                                onClick = { onOpen(favorite.path) },
                                color = SurfaceDark,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    AsyncImage(
                                        model = favorite.poster,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(width = 52.dp, height = 72.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(SurfaceHigher),
                                    )
                                    Column(Modifier.padding(start = 12.dp).weight(1f)) {
                                        Text(favorite.title, fontWeight = FontWeight.SemiBold, maxLines = 2)
                                        Text(favorite.info, color = TextDim, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                                    }
                                    Icon(Icons.Default.Favorite, contentDescription = "В избранном", tint = Accent)
                                }
                            }
                        }
                    }
                }
            }

            else -> SettingsScreen(
                selectedTheme = themeVariant,
                onThemeChange = onThemeChange,
                playerTheme = playerTheme,
                onPlayerThemeChange = onPlayerThemeChange,
                onLogout = onLogout,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
        }

        GlassPanel(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 0.dp, bottomEnd = 0.dp),
        ) {
            NavigationBar(containerColor = Color.Transparent) {
                val icons = listOf(
                    Icons.Default.Home,
                    Icons.Default.Movie,
                    Icons.Default.Person,
                    Icons.Default.Settings,
                )
                destinationTitles.forEachIndexed { index, title ->
                    NavigationBarItem(
                        selected = selectedDestination == index,
                        onClick = { onDestinationSelected(index) },
                        icon = { Icon(icons[index], contentDescription = null) },
                        label = { Text(title) },
                        colors = androidx.compose.material3.NavigationBarItemDefaults.colors(
                            selectedIconColor = Accent,
                            selectedTextColor = Accent,
                            indicatorColor = SurfaceHigher,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun ContinueWatchingSection(
    recent: List<WatchedItem>,
    prefs: android.content.SharedPreferences,
    onContinue: (WatchedItem) -> Unit,
) {
    val items = recent.filter { it.positionMs > 0 }.take(10)
    if (items.isEmpty()) return

    Column {
        Text(
            "Продолжить просмотр",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(items, key = { "continue:${it.path}" }) { watched ->
                Surface(
                    onClick = { onContinue(watched) },
                    color = SurfaceDark,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.width(260.dp),
                ) {
                    Row(
                        Modifier.padding(9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AsyncImage(
                            model = watched.poster,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(width = 54.dp, height = 76.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(SurfaceHigher),
                        )
                        Column(Modifier.padding(start = 10.dp).weight(1f)) {
                            Text(
                                watched.title,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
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
                                androidx.compose.material3.LinearProgressIndicator(
                                    progress = {
                                        (watched.positionMs.toFloat() / duration).coerceIn(0f, 1f)
                                    },
                                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                    color = Accent,
                                    trackColor = SurfaceHigher,
                                )
                            }
                        }
                        Icon(Icons.Default.PlayArrow, contentDescription = "Продолжить", tint = Accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsScreen(
    selectedTheme: FoxThemeVariant,
    onThemeChange: (FoxThemeVariant) -> Unit,
    playerTheme: PlayerColorTheme,
    onPlayerThemeChange: (PlayerColorTheme) -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showLogoutConfirmation by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var checkingUpdate by remember { mutableStateOf(false) }
    var updateMessage by remember { mutableStateOf<String?>(null) }
    var pendingApk by remember { mutableStateOf<File?>(null) }

    Column(
        modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(
            color = SurfaceDark,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Оформление", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FoxThemeVariant.entries.forEach { variant ->
                        FilterChip(
                            selected = selectedTheme == variant,
                            onClick = { onThemeChange(variant) },
                            label = { Text(variant.title) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Accent,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        )
                    }
                }
            }
        }

        Surface(
            color = SurfaceDark,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = {
                        checkingUpdate = true
                        updateMessage = "Проверяю GitHub Releases…"
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                runCatching { fetchLatestUpdate(BuildConfig.VERSION_NAME) }
                            }
                            result.onSuccess { update ->
                                if (update == null) {
                                    updateMessage = "Установлена последняя версия."
                                    pendingApk = null
                                    checkingUpdate = false
                                } else {
                                    updateMessage = "Доступно обновление ${update.version}. Скачиваю APK…"
                                    val download = withContext(Dispatchers.IO) {
                                        runCatching { downloadUpdate(context, update) }
                                    }
                                    download.onSuccess { apk ->
                                        pendingApk = apk
                                        if (context.packageManager.canRequestPackageInstalls()) {
                                            runCatching { installUpdate(context, apk) }
                                                .onSuccess {
                                                    updateMessage = "Подтвердите установку в системном окне."
                                                }
                                                .onFailure {
                                                    updateMessage = "Не удалось открыть установщик: ${it.message}"
                                                }
                                        } else {
                                            updateMessage = "APK скачан. Разрешите установку из этого источника, затем нажмите «Установить обновление»."
                                            context.startActivity(
                                                Intent(
                                                    AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                                    Uri.parse("package:${context.packageName}"),
                                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                            )
                                        }
                                        checkingUpdate = false
                                    }.onFailure {
                                        updateMessage = "Не удалось скачать обновление: ${it.message}"
                                        checkingUpdate = false
                                    }
                                }
                            }.onFailure {
                                updateMessage = "Не удалось проверить обновления: ${it.message}"
                                checkingUpdate = false
                            }
                        }
                    },
                    enabled = !checkingUpdate,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (checkingUpdate) "Проверка…" else "Проверить автообновление")
                }
                pendingApk?.let { apk ->
                    TextButton(
                        onClick = {
                            if (context.packageManager.canRequestPackageInstalls()) {
                                runCatching { installUpdate(context, apk) }
                                    .onFailure {
                                        updateMessage = "Не удалось открыть установщик: ${it.message}"
                                    }
                            } else {
                                context.startActivity(
                                    Intent(
                                        AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                        Uri.parse("package:${context.packageName}"),
                                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Установить обновление")
                    }
                }
                updateMessage?.let { Text(it, color = TextDim, style = MaterialTheme.typography.bodySmall) }
                TextButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Latkovsky/FOXrezka"))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }.onFailure {
                            updateMessage = "Не удалось открыть GitHub: ${it.message}"
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Репозиторий FOXrezka на GitHub")
                }
            }
        }

        Surface(
            color = SurfaceDark,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(vertical = 8.dp)) {
                Text(
                    "Цвет плеера",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
                ScrollableTabRow(
                    selectedTabIndex = PlayerColorTheme.entries.indexOf(playerTheme),
                    containerColor = Color.Transparent,
                    contentColor = Accent,
                    edgePadding = 12.dp,
                ) {
                    PlayerColorTheme.entries.forEach { variant ->
                        Tab(
                            selected = playerTheme == variant,
                            onClick = { onPlayerThemeChange(variant) },
                            text = {
                                Text(
                                    variant.title,
                                    color = if (playerTheme == variant) variant.accent else TextDim,
                                )
                            },
                        )
                    }
                }
            }
        }

        Surface(
            onClick = { showLogoutConfirmation = true },
            color = SurfaceDark,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, tint = Accent)
                Text(
                    "Выйти из аккаунта",
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 12.dp).weight(1f),
                )
            }
        }

        Spacer(Modifier.weight(1f))
        Text(
            "Версия ${BuildConfig.VERSION_NAME}",
            color = TextDim,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
    }

    if (showLogoutConfirmation) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirmation = false },
            title = { Text("Выйти из аккаунта?") },
            text = { Text("Вы уверены?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLogoutConfirmation = false
                        onLogout()
                    },
                ) {
                    Text("Выйти")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutConfirmation = false }) {
                    Text("Отмена")
                }
            },
        )
    }
}

@Composable
private fun PosterCard(card: Card, onClick: () -> Unit) {
    val context = LocalContext.current
    val imageRequest = remember(card.poster) {
        coil.request.ImageRequest.Builder(context)
            .data(card.poster)
            .crossfade(false)
            .memoryCacheKey(card.poster)
            .diskCacheKey(card.poster)
            .size(360, 540)
            .build()
    }
    GlassPanel(
        Modifier.fillMaxWidth().aspectRatio(0.5f),
        shape = RoundedCornerShape(16.dp),
        onClick = onClick,
    ) {
        Column(Modifier.fillMaxSize().padding(7.dp)) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(11.dp))
                    .background(SurfaceHigher),
            ) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = card.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Spacer(Modifier.height(7.dp))
            Text(
                card.title,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                card.info.ifBlank { " " },
                style = MaterialTheme.typography.labelSmall,
                color = TextDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun DetailScreen(
    detail: MovieDetail,
    prefs: android.content.SharedPreferences,
    resumeItem: WatchedItem?,
    watchStatus: WatchStatus?,
    isFavorite: Boolean,
    busy: Boolean,
    onBack: () -> Unit,
    onToggleFavorite: () -> Unit,
    onWatchStatusChange: (WatchStatus?) -> Unit,
    onPlay: (String, String, String) -> Unit,
) {
    val availableTranslators = remember(detail.path) {
        detail.translators.filterNot { it.premium }
    }
    var translator by remember(detail.path) {
        mutableStateOf(
            resumeItem?.translatorId?.takeIf { id -> availableTranslators.any { it.id == id } }
                ?: detail.defaultTranslator.takeIf { id -> availableTranslators.any { it.id == id } }
                ?: availableTranslators.firstOrNull()?.id.orEmpty(),
        )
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
            .collect { position ->
                prefs.edit().putInt(detailScrollKey, position).apply()
            }
    }

    BackHandler(onBack = onBack)

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        GlassPanel(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            shape = RoundedCornerShape(18.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        "КАРТОЧКА",
                        color = TextDim,
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Text(
                        detail.mediaType,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = if (isFavorite) "Убрать из избранного" else "В избранное",
                        tint = if (isFavorite) Accent else TextDim,
                    )
                }
            }
        }

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(detailScrollState),
        ) {
            GlassPanel(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(24.dp),
            ) {
                Column {
                    Row(
                        Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        AsyncImage(
                            model = detail.poster,
                            contentDescription = detail.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .width(112.dp)
                                .height(168.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(SurfaceHigher),
                        )
                        Column(
                            Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(9.dp),
                        ) {
                            Text(
                                detail.title,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (detail.originalTitle.isNotBlank()) {
                                Text(
                                    detail.originalTitle,
                                    color = TextDim,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                listOfNotNull(
                                    detail.releaseDate.takeIf { it.isNotBlank() },
                                    detail.runtime.takeIf { it.isNotBlank() },
                                    if (detail.isSeries && detail.episodeCount > 0u) {
                                        "${detail.episodeCount} серий"
                                    } else {
                                        null
                                    },
                                ).forEach { value ->
                                    Surface(
                                        color = SurfaceHigher.copy(alpha = 0.66f),
                                        shape = RoundedCornerShape(10.dp),
                                    ) {
                                        Text(
                                            value,
                                            color = TextDim,
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                                if (detail.rating.isNotBlank()) {
                                    Surface(
                                        color = Color(0xFFFFC94D).copy(alpha = 0.12f),
                                        shape = RoundedCornerShape(10.dp),
                                    ) {
                                        Text(
                                            "★ ${detail.rating}",
                                            color = Color(0xFFFFC94D),
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.labelMedium,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (detail.genres.isNotBlank()) {
                        Text(
                            detail.genres,
                            color = TextDim,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                        )
                    }
                }
            }

                GlassPanel(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Text(
                            "Мой статус",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            WatchStatus.entries.forEach { status ->
                                FilterChip(
                                    selected = watchStatus == status,
                                    onClick = {
                                        onWatchStatusChange(if (watchStatus == status) null else status)
                                    },
                                    label = { Text(status.title) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = Accent.copy(alpha = 0.2f),
                                        selectedLabelColor = Accent,
                                    ),
                                )
                            }
                    }
                }
                }

                if (detail.description.isNotBlank()) {
                    GlassPanel(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(20.dp),
                    ) {
                        Column(Modifier.fillMaxWidth().padding(16.dp)) {
                            Text(
                                "О сюжете",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                detail.description,
                                color = TextDim,
                                style = MaterialTheme.typography.bodyMedium,
                                lineHeight = 23.sp,
                            )
                        }
                    }
                }

                if (availableTranslators.isNotEmpty()) {
                        GlassPanel(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(20.dp),
                        ) {
                            Column(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
                                Text(
                                    "Озвучка",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                )
                                Spacer(Modifier.height(10.dp))
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 14.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    items(availableTranslators, key = { it.id }) { t ->
                                        val selected = translator == t.id
                                        Surface(
                                            onClick = { translator = t.id },
                                            color = if (selected) Accent.copy(alpha = 0.16f) else SurfaceDark,
                                            shape = RoundedCornerShape(16.dp),
                                            border = androidx.compose.foundation.BorderStroke(
                                                width = 1.dp,
                                                color = when {
                                                    selected -> Accent
                                                    t.premium -> Color(0xFFFFC45B).copy(alpha = 0.72f)
                                                    else -> SurfaceHigher
                                                },
                                            ),
                                        ) {
                                            Column(
                                                Modifier
                                                    .widthIn(min = 132.dp, max = 210.dp)
                                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                            ) {
                                                Text(
                                                    t.name,
                                                    color = if (selected) Accent else MaterialTheme.colorScheme.onSurface,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    when {
                                                        t.premium && selected -> "✓ Выбрана · Premium"
                                                        t.premium -> "✦ Premium-озвучка"
                                                        selected -> "Выбрана"
                                                        else -> "Озвучка"
                                                    },
                                                    color = when {
                                                        selected -> Accent
                                                        t.premium -> Color(0xFFFFC45B)
                                                        else -> TextDim
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                )
                                            }
                                        }
                                    }
                            }
                        }
                    }
                }

                if (detail.seasons.isNotEmpty()) {
                        GlassPanel(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(20.dp),
                        ) {
                            Column(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
                                Text(
                                    "Сезон",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                )
                                Spacer(Modifier.height(8.dp))
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 14.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    items(detail.seasons, key = { it.id }) { s ->
                                        FilterChip(
                                            selected = season == s.id,
                                            onClick = {
                                                season = s.id
                                                episode = s.episodes.firstOrNull()?.episodeId ?: ""
                                            },
                                            label = { Text(s.title) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = Accent.copy(alpha = 0.2f),
                                                selectedLabelColor = Accent,
                                            ),
                                        )
                                    }
                                }

                                val current = detail.seasons.firstOrNull { it.id == season }
                                if (current != null && current.episodes.isNotEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        "Серия",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 14.dp),
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    FlowRow(
                                        modifier = Modifier.padding(horizontal = 14.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        current.episodes.forEach { e ->
                                            FilterChip(
                                                selected = episode == e.episodeId,
                                                onClick = { episode = e.episodeId },
                                                label = { Text(e.title) },
                                                colors = FilterChipDefaults.filterChipColors(
                                                    selectedContainerColor = Accent.copy(alpha = 0.2f),
                                                    selectedLabelColor = Accent,
                                                ),
                                            )
                                        }
                                    }
                                }
                            }
                    }
                }

                Spacer(Modifier.height(16.dp))
        }

        GlassPanel(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 0.dp, bottomEnd = 0.dp),
        ) {
            Button(
                onClick = { onPlay(translator, season, episode) },
                enabled = !busy,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
                    .navigationBarsPadding()
                    .height(52.dp),
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (detail.isSeries) "Смотреть серию" else "Смотреть",
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
