package com.latkovsky.rezka

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun LiquidGlassBackground(modifier: Modifier = Modifier) {
    Box(modifier.background(Bg)) {
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        listOf(
                            Bg,
                            SurfaceDark.copy(alpha = 0.94f),
                            Bg,
                        ),
                    ),
                ),
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(Accent.copy(alpha = 0.12f), Color.Transparent),
                        radius = 760f,
                    ),
                ),
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(AccentTeal.copy(alpha = 0.09f), Color.Transparent),
                        radius = 620f,
                    ),
                ),
        )
    }
}

@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(22.dp),
    borderWidth: Dp = 1.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val panelBrush = Brush.linearGradient(
        listOf(
            SurfaceDark.copy(alpha = 0.84f),
            SurfaceHigher.copy(alpha = 0.66f),
            SurfaceDark.copy(alpha = 0.76f),
        ),
    )
    val edgeBrush = Brush.linearGradient(
        listOf(
            Color.White.copy(alpha = 0.30f),
            Accent.copy(alpha = 0.34f),
            Color.White.copy(alpha = 0.08f),
        ),
    )
    Box(
        modifier
            .clip(shape)
            .background(panelBrush)
            .background(
                Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.055f), Color.Transparent),
                ),
                shape,
            )
            .border(borderWidth, edgeBrush, shape)
            .then(if (onClick == null) Modifier else Modifier.clickable(onClick = onClick)),
    ) {
        content()
    }
}
