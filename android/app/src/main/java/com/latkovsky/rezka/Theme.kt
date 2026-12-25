package com.latkovsky.rezka

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowInsetsControllerCompat

val Bg = Color(0xFF000000)
val SurfaceDark = Color(0xFF0B0B0C)
val SurfaceHigher = Color(0xFF151517)
val Outline = Color(0xFF222225)
val TextPrimary = Color(0xFFF5F5F5)
val TextDim = Color(0xFF8A8A8E)
val TextFaint = Color(0xFF5C5C60)
val Accent = Color(0xFFF5F5F5)
val AccentTeal = Accent
val PremiumGold = Color(0xFFE6B450)

private val FoxColors = darkColorScheme(
    primary = Accent,
    onPrimary = Color.Black,
    primaryContainer = SurfaceHigher,
    onPrimaryContainer = TextPrimary,
    secondary = TextDim,
    onSecondary = Color.Black,
    background = Bg,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceHigher,
    onSurfaceVariant = TextDim,
    outline = Outline,
    outlineVariant = Color(0xFF18181B),
    error = Color(0xFFFF6B6B),
    onError = Color.Black,
)

private val FoxTypography = Typography().run {
    copy(
        displayLarge = displayLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-1.4).sp),
        displayMedium = displayMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-1.0).sp),
        displaySmall = displaySmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp),
        headlineLarge = headlineLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp),
        headlineMedium = headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp),
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.25).sp),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.15).sp),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.Medium),
        labelLarge = labelLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp),
        labelMedium = labelMedium.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.4.sp),
        labelSmall = labelSmall.copy(fontWeight = FontWeight.Medium, letterSpacing = 1.2.sp),
    )
}

@Composable
fun FoxrezkaTheme(content: @Composable () -> Unit) {
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window
        if (window != null) {
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
            WindowInsetsControllerCompat(window, view).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        }
    }
    MaterialTheme(colorScheme = FoxColors, typography = FoxTypography, content = content)
}
