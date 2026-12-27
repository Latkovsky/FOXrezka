package com.latkovsky.rezka

import android.content.Context
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.latkovsky.rezka.core.Card
import com.latkovsky.rezka.core.Client
import com.latkovsky.rezka.core.CoreException
import com.latkovsky.rezka.core.MovieDetail
import com.latkovsky.rezka.core.StreamSet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

object Core {
    val client: Client by lazy { Client() }
}

private const val PREFS = APP_PREFERENCES_NAME
private const val RECENT_KEY = "recently_watched"
private const val HOME_CACHE_KEY = "homepage_series"
private const val HOME_NEXT_PAGE_KEY = "homepage_next_page"
private const val HOME_HAS_MORE_KEY = "homepage_has_more"
private const val LAST_DESTINATION_KEY = "last_destination"
internal const val LAST_CATEGORY_KEY = "last_catalog_category"
internal const val HOME_SCROLL_KEY = "home_scroll"

private sealed interface Screen {
    data object Home : Screen
    data class Detail(
        val detail: MovieDetail,
        val resumeItem: WatchedItem? = null,
        val newEpisodesAtOpen: Int = 0,
    ) : Screen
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

internal data class WatchedItem(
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

internal data class FavoriteItem(
    val path: String,
    val title: String,
    val poster: String,
    val info: String,
)

internal enum class WatchStatus(val title: String) {
    WATCHING("Смотрю"),
    PLANNED("В планах"),
    WATCHED("Просмотрено"),
    DROPPED("Заброшено"),
}

internal data class WatchListItem(
    val path: String,
    val title: String,
    val poster: String,
    val info: String,
    val status: WatchStatus,
    val latestEpisodeCount: Int = 0,
    val seenEpisodeCount: Int = 0,
)

internal data class CatalogSnapshot(
    val cards: List<Card>,
    val nextPage: Int,
    val hasMore: Boolean,
)

private const val FAVORITES_KEY = "favorites"
private const val WATCH_LIST_KEY = "watch_list"
private const val LAST_SERIES_UPDATE_CHECK_KEY = "last_series_update_check"
private const val COMPLETED_SERIES_KEY = "completed_series_episodes"
private const val PREMIUM_VOICEOVERS_KEY = "premium_voiceovers_enabled"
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
                            latestEpisodeCount = item.optInt("latestEpisodeCount"),
                            seenEpisodeCount = item.optInt("seenEpisodeCount"),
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
                .put("status", item.status.name)
                .put("latestEpisodeCount", item.latestEpisodeCount)
                .put("seenEpisodeCount", item.seenEpisodeCount),
        )
    }
    prefs.edit().putString(WATCH_LIST_KEY, json.toString()).apply()
}

internal data class ReleaseUpdate(
    val version: String,
    val downloadUrl: String,
    val fileName: String,
    val sizeBytes: Long,
    val sha256: String,
)

internal fun fetchLatestUpdate(currentVersion: String): ReleaseUpdate? {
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

internal fun downloadUpdate(context: Context, update: ReleaseUpdate): File {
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

internal fun installUpdate(context: Context, apk: File) {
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

internal fun saveCachedHomepage(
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

internal fun Throwable.userMessage(): String = when (this) {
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
    var checkingSeriesUpdates by remember { mutableStateOf(false) }
    var cachedHome by remember { mutableStateOf(loadCachedHomepage(prefs)) }
    var cachedHomeNextPage by remember {
        mutableIntStateOf(prefs.getInt(HOME_NEXT_PAGE_KEY, 2).coerceAtLeast(2))
    }
    var cachedHomeHasMore by remember { mutableStateOf(prefs.getBoolean(HOME_HAS_MORE_KEY, true)) }
    var catalogCache by remember { mutableStateOf<Map<String, CatalogSnapshot>>(emptyMap()) }
    var completedSeriesEpisodes by remember {
        mutableStateOf(prefs.getStringSet(COMPLETED_SERIES_KEY, emptySet()).orEmpty().toSet())
    }
    var premiumVoiceoversEnabled by remember {
        mutableStateOf(prefs.getBoolean(PREMIUM_VOICEOVERS_KEY, true))
    }
    var selectedDestination by rememberSaveable {
        mutableIntStateOf(prefs.getInt(LAST_DESTINATION_KEY, 0).coerceIn(0, 3))
    }
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var errorRetry by remember { mutableStateOf<(() -> Unit)?>(null) }
    var availableUpdate by remember { mutableStateOf<ReleaseUpdate?>(null) }
    var downloadedUpdateApk by remember { mutableStateOf<File?>(null) }
    var updateActionRunning by remember { mutableStateOf(false) }
    var updateMessage by remember { mutableStateOf<String?>(null) }
    var showExitConfirmation by remember { mutableStateOf(false) }

    suspend fun checkSeriesUpdates(force: Boolean = false) {
        if (checkingSeriesUpdates) return
        val now = System.currentTimeMillis()
        val lastCheck = prefs.getLong(LAST_SERIES_UPDATE_CHECK_KEY, 0L)
        if (!force && !shouldCheckSeriesUpdates(lastCheck, now)) return
        val tracked = watchItems.filter { it.status == WatchStatus.WATCHING }
        if (tracked.isEmpty()) {
            prefs.edit().putLong(LAST_SERIES_UPDATE_CHECK_KEY, now).apply()
            return
        }

        checkingSeriesUpdates = true
        try {
            val results = withContext(Dispatchers.IO) {
                tracked.chunked(4).flatMap { batch ->
                    coroutineScope {
                        batch.map { item ->
                            async {
                                item.path to runCatching { Core.client.open(item.path) }
                            }
                        }.awaitAll()
                    }
                }
            }
            var updated = watchItems
            results.forEach { (path, result) ->
                result.getOrNull()?.takeIf { it.isSeries }?.let { detail ->
                    updated = updateTrackedEpisodeCount(
                        updated,
                        path,
                        detail.episodeCount.toInt(),
                    )
                }
            }
            if (updated != watchItems) {
                watchItems = updated
                saveWatchList(prefs, updated)
            }
            prefs.edit().putLong(LAST_SERIES_UPDATE_CHECK_KEY, now).apply()
        } finally {
            checkingSeriesUpdates = false
        }
    }

    LaunchedEffect(loggedIn) {
        if (loggedIn) checkSeriesUpdates()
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
        if (!shouldCheckForUpdates(prefs)) return@LaunchedEffect
        recordUpdateCheck(prefs)
        val result = withContext(Dispatchers.IO) {
            runCatching { fetchLatestUpdate(BuildConfig.VERSION_NAME) }
        }
        result.onSuccess { release ->
            if (release != null) availableUpdate = release
        }.onFailure {
            updateMessage = "Не удалось автоматически проверить обновления: ${it.message}"
        }
    }

    BackHandler(enabled = screen == Screen.Home && !showExitConfirmation) {
        showExitConfirmation = true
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
        if (busy) return
        busy = true
        error = null
        errorRetry = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { Core.client.open(path) }
            }
            busy = false
            result
                .onSuccess { detail ->
                    val tracked = watchItems.firstOrNull { it.path == detail.path }
                    val newEpisodes = tracked?.let(::newEpisodeCount) ?: 0
                    if (newEpisodes > 0) {
                        watchItems = markTrackedEpisodesSeen(watchItems, detail.path)
                        saveWatchList(prefs, watchItems)
                    }
                    screen = Screen.Detail(detail, resumeItem, newEpisodes)
                }
                .onFailure {
                    error = it.userMessage()
                    errorRetry = { openDetail(path, resumeItem) }
                }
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
            latestEpisodeCount = detail.episodeCount.toInt(),
            seenEpisodeCount = detail.episodeCount.toInt(),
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
        if (busy) return
        busy = true
        error = null
        errorRetry = null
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
                .onFailure {
                    error = it.userMessage()
                    errorRetry = { startPlayback(detail, translatorId, seasonId, episodeId, startAtMs) }
                }
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize()) {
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
                        checkingSeriesUpdates = checkingSeriesUpdates,
                        onCheckSeriesUpdates = {
                            scope.launch { checkSeriesUpdates(force = true) }
                        },
                        premiumVoiceoversEnabled = premiumVoiceoversEnabled,
                        onPremiumVoiceoversChange = { enabled ->
                            premiumVoiceoversEnabled = enabled
                            prefs.edit().putBoolean(PREMIUM_VOICEOVERS_KEY, enabled).apply()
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
                        cachedHome = cachedHome,
                        onHomeCardsUpdated = { cachedHome = it },
                        homeNextPage = cachedHomeNextPage,
                        homeHasMore = cachedHomeHasMore,
                        onHomePaginationUpdated = { nextPage, hasMore ->
                            cachedHomeNextPage = nextPage
                            cachedHomeHasMore = hasMore
                            prefs.edit()
                                .putInt(HOME_NEXT_PAGE_KEY, nextPage)
                                .putBoolean(HOME_HAS_MORE_KEY, hasMore)
                                .apply()
                        },
                        catalogCache = catalogCache,
                        onCatalogCacheUpdated = { key, snapshot ->
                            catalogCache = if (snapshot == null) {
                                catalogCache - key
                            } else {
                                (catalogCache.filterKeys { it != key } + (key to snapshot)).entries
                                    .toList()
                                    .takeLast(3)
                                    .associate { entry -> entry.key to entry.value }
                            }
                        },
                        prefs = prefs,
                        selectedDestination = selectedDestination,
                        onDestinationSelected = {
                            selectedDestination = it
                            prefs.edit().putInt(LAST_DESTINATION_KEY, it).apply()
                            if (it == 2) {
                                scope.launch { checkSeriesUpdates() }
                            }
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
                        newEpisodeCount = current.newEpisodesAtOpen,
                        busy = busy,
                        premiumVoiceoversEnabled = premiumVoiceoversEnabled,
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
                                translators = args.detail.translators.filter {
                                    premiumVoiceoversEnabled || !it.premium
                                },
                                selectedTranslatorId = args.translatorId,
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
                        onDismissRequest = {
                            error = null
                            errorRetry = null
                        },
                        confirmButton = {
                            val retry = errorRetry
                            if (retry == null) {
                                TextButton(
                                    onClick = {
                                        error = null
                                        errorRetry = null
                                    },
                                ) { Text("Ок") }
                            } else {
                                TextButton(
                                    onClick = {
                                        error = null
                                        errorRetry = null
                                        retry()
                                    },
                                ) { Text("Повторить") }
                            }
                        },
                        dismissButton = if (errorRetry != null) {
                            {
                                TextButton(
                                    onClick = {
                                        error = null
                                        errorRetry = null
                                    },
                                ) { Text("Закрыть") }
                            }
                        } else null,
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

    if (showExitConfirmation) {
        AlertDialog(
            onDismissRequest = { showExitConfirmation = false },
            title = { Text("Выйти из приложения?") },
            text = { Text("Вы действительно хотите закрыть FOXrezka?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showExitConfirmation = false
                        context.findActivity()?.finish()
                    },
                ) {
                    Text("Выйти")
                }
            },
            dismissButton = {
                TextButton(onClick = { showExitConfirmation = false }) {
                    Text("Остаться")
                }
            },
        )
    }
}

private tailrec fun Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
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
