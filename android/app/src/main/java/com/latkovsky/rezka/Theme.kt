package com.latkovsky.rezka

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.Color
import androidx.core.view.WindowInsetsControllerCompat

enum class FoxThemeVariant(val key: String, val title: String) {
    DARK("dark", "Чёрная"),
    GREEN("green", "Зеленая"),
    WHITE("white", "Белая");

    companion object {
        fun fromKey(key: String?): FoxThemeVariant =
            entries.firstOrNull { it.key == key } ?: GREEN
    }
}

enum class PlayerColorTheme(
    val key: String,
    val title: String,
    val accent: Color,
) {
    NEUTRAL("neutral", "Нейтральная", Color(0xFFE0E2E7)),
    BLUE("blue", "Синяя", Color(0xFF64B5F6)),
    GREEN("green", "Зелёная", Color(0xFF62F514)),
    AMBER("amber", "Янтарная", Color(0xFFFFC45B));

    companion object {
        fun fromKey(key: String?): PlayerColorTheme =
            entries.firstOrNull { it.key == key } ?: NEUTRAL
    }
}

private data class Palette(
    val accent: Color,
    val accentSecondary: Color,
    val background: Color,
    val surface: Color,
    val surfaceHigher: Color,
    val textDim: Color,
    val foreground: Color,
    val foregroundMuted: Color,
    val outline: Color,
    val light: Boolean = false,
)

private val GreenPalette = Palette(
    accent = Color(0xFF75E6B8),
    accentSecondary = Color(0xFF93D9EE),
    background = Color(0xFF0A1114),
    surface = Color(0xFF172127),
    surfaceHigher = Color(0xFF223139),
    textDim = Color(0xFFA1B3B7),
    foreground = Color(0xFFF0F7F7),
    foregroundMuted = Color(0xFFC5D5D6),
    outline = Color(0xFF486068),
)

private val DarkPalette = Palette(
    accent = Color(0xFF75E6B8),
    accentSecondary = Color(0xFF93D9EE),
    background = Color(0xFF000000),
    surface = Color(0xFF090909),
    surfaceHigher = Color(0xFF171717),
    textDim = Color(0xFFA3A3A3),
    foreground = Color(0xFFF5F5F5),
    foregroundMuted = Color(0xFFD0D0D0),
    outline = Color(0xFF333333),
)

private val WhitePalette = Palette(
    accent = Color(0xFF326D86),
    accentSecondary = Color(0xFF638CB0),
    background = Color(0xFFEAF1F5),
    surface = Color(0xFFF6FAFC),
    surfaceHigher = Color(0xFFE2ECF1),
    textDim = Color(0xFF586B78),
    foreground = Color(0xFF14212A),
    foregroundMuted = Color(0xFF425662),
    outline = Color(0xFFBDCDD6),
    light = true,
)

private var currentPalette by mutableStateOf(GreenPalette)

val Accent: Color get() = currentPalette.accent
val AccentTeal: Color get() = currentPalette.accentSecondary
val Bg: Color get() = currentPalette.background
val SurfaceDark: Color get() = currentPalette.surface.copy(alpha = 0.84f)
val SurfaceHigher: Color get() = currentPalette.surfaceHigher.copy(alpha = 0.78f)
val TextDim: Color get() = currentPalette.textDim

fun setFoxTheme(variant: FoxThemeVariant) {
    currentPalette = when (variant) {
        FoxThemeVariant.DARK -> DarkPalette
        FoxThemeVariant.GREEN -> GreenPalette
        FoxThemeVariant.WHITE -> WhitePalette
    }
}

@Composable
fun FoxrezkaTheme(content: @Composable () -> Unit) {
    val palette = currentPalette
    val view = LocalView.current
    val colors = if (palette.light) {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = Color(0xFF102027),
            secondary = palette.accentSecondary,
            onSecondary = Color.White,
            background = palette.background,
            onBackground = palette.foreground,
            surface = palette.surface,
            onSurface = palette.foreground,
            surfaceVariant = palette.surfaceHigher,
            onSurfaceVariant = palette.foregroundMuted,
            outline = palette.outline,
            outlineVariant = palette.outline.copy(alpha = 0.62f),
        )
    } else {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = Color.Black,
            secondary = palette.accentSecondary,
            onSecondary = Color.Black,
            background = palette.background,
            onBackground = palette.foreground,
            surface = palette.surface,
            onSurface = palette.foreground,
            surfaceVariant = palette.surfaceHigher,
            onSurfaceVariant = palette.foregroundMuted,
            outline = palette.outline,
            outlineVariant = palette.outline.copy(alpha = 0.62f),
        )
    }
    SideEffect {
        val window = (view.context as? Activity)?.window
        if (window != null) {
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
            WindowInsetsControllerCompat(window, view).apply {
                isAppearanceLightStatusBars = palette.light
                isAppearanceLightNavigationBars = palette.light
            }
        }
    }
    MaterialTheme(colorScheme = colors, content = content)
}
