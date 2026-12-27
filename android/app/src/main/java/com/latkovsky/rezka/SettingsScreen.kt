package com.latkovsky.rezka

import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun SettingsScreen(
    premiumVoiceoversEnabled: Boolean,
    onPremiumVoiceoversChange: (Boolean) -> Unit,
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
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Text(
            "Настройки",
            color = TextPrimary,
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 8.dp, bottom = 18.dp),
        )

        FoxSectionLabel("Контент")
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { onPremiumVoiceoversChange(!premiumVoiceoversEnabled) }
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "Премиум-озвучка",
                    color = TextPrimary,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    if (premiumVoiceoversEnabled) {
                        "Показывать премиум-переводы с золотой отметкой"
                    } else {
                        "Премиум-переводы скрыты"
                    },
                    color = TextDim,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            FoxToggle(
                checked = premiumVoiceoversEnabled,
                onCheckedChange = onPremiumVoiceoversChange,
            )
        }
        FoxDivider()
        Spacer(Modifier.height(22.dp))

        FoxSectionLabel("Приложение")
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(enabled = !checkingUpdate) {
                    val prefs = context.getSharedPreferences(
                        APP_PREFERENCES_NAME,
                        android.content.Context.MODE_PRIVATE,
                    )
                    if (!shouldCheckForUpdates(prefs)) {
                        updateMessage = "Проверка выполняется не чаще одного раза за 12 часов."
                        return@clickable
                    }
                    recordUpdateCheck(prefs)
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
                }
                .padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "Проверить обновление",
                    color = TextPrimary,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    if (checkingUpdate) "Проверяю…" else "Текущая версия ${BuildConfig.VERSION_NAME}",
                    color = TextDim,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Icon(Icons.Default.Refresh, contentDescription = null, tint = TextDim, modifier = Modifier.size(20.dp))
        }
        FoxDivider()
        pendingApk?.let { apk ->
            Text(
                "Установить обновление",
                color = TextPrimary,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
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
                    }
                    .padding(vertical = 14.dp),
            )
            FoxDivider()
        }
        updateMessage?.let { message ->
            Text(
                message,
                color = TextDim,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(vertical = 10.dp),
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .clickable {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Latkovsky/FOXrezka"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }.onFailure {
                        updateMessage = "Не удалось открыть GitHub: ${it.message}"
                    }
                }
                .padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Репозиторий FOXrezka на GitHub",
                color = TextPrimary,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Icon(
                Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = TextDim,
                modifier = Modifier.size(18.dp),
            )
        }
        FoxDivider()
        Spacer(Modifier.height(22.dp))

        FoxSectionLabel("Аккаунт")
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { showLogoutConfirmation = true }
                .padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Выйти из аккаунта",
                color = TextPrimary,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
        }
        FoxDivider()

        Spacer(Modifier.height(36.dp))
        Text(
            "FOXREZKA ${BuildConfig.VERSION_NAME}",
            color = TextFaint,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Spacer(Modifier.height(28.dp))
    }

    if (showLogoutConfirmation) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirmation = false },
            containerColor = SurfaceDark,
            titleContentColor = TextPrimary,
            textContentColor = TextDim,
            title = { Text("Выйти из аккаунта?") },
            text = { Text("Сессия будет удалена с этого устройства.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLogoutConfirmation = false
                        onLogout()
                    },
                ) {
                    Text("Выйти", color = TextPrimary)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutConfirmation = false }) {
                    Text("Отмена", color = TextDim)
                }
            },
        )
    }
}

@Composable
private fun FoxToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Box(
        Modifier
            .size(width = 44.dp, height = 24.dp)
            .background(
                if (checked) Accent else SurfaceHigher,
                RoundedCornerShape(12.dp),
            )
            .border(1.dp, if (checked) Accent else Outline, RoundedCornerShape(12.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(3.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .size(18.dp)
                .background(if (checked) Color.Black else TextDim, CircleShape),
        )
    }
}
