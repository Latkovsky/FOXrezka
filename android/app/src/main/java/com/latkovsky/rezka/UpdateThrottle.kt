package com.latkovsky.rezka

import android.content.SharedPreferences

internal const val UPDATE_CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L
internal const val UPDATE_CHECK_TIMESTAMP_KEY = "last_update_check"
internal const val APP_PREFERENCES_NAME = "rezka"

internal fun updateCheckAllowed(lastCheckMs: Long, nowMs: Long): Boolean =
    lastCheckMs <= 0L || nowMs - lastCheckMs >= UPDATE_CHECK_INTERVAL_MS

internal fun shouldCheckForUpdates(
    prefs: SharedPreferences,
    nowMs: Long = System.currentTimeMillis(),
): Boolean = updateCheckAllowed(
    lastCheckMs = prefs.getLong(UPDATE_CHECK_TIMESTAMP_KEY, 0L),
    nowMs = nowMs,
)

internal fun recordUpdateCheck(
    prefs: SharedPreferences,
    nowMs: Long = System.currentTimeMillis(),
) {
    prefs.edit().putLong(UPDATE_CHECK_TIMESTAMP_KEY, nowMs).apply()
}
