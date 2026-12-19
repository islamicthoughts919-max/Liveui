package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Ambient aurora backdrop that gives frosted / blurred-glass cards rich light to refract.
 * Uses hardware RenderEffect blur on Android 12+ mobile/tablet and silky multi-stop radial
 * gradients on Android TV or older APIs for smooth 60fps scrolling everywhere.
 */
@Composable
fun BlurredGlassBackground(
    isTv: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val useRealBlur = !isTv && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to Color(0xFF070B16),
                    0.5f to Color(0xFF0B1326),
                    1f to Color(0xFF060912)
                )
            )
    ) {
        // Ambient light orbs placed behind frosted glass surfaces
        Box(
            modifier = Modifier
                .fillMaxSize()
                .let { if (useRealBlur) it.blur(radius = 85.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded) else it }
        ) {
            // Top-left Broadcast Cyan aurora
            Box(
                modifier = Modifier
                    .size(340.dp)
                    .align(Alignment.TopStart)
                    .offset(x = (-100).dp, y = (-80).dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                BroadcastCyan.copy(alpha = if (useRealBlur) 0.30f else 0.16f),
                                BroadcastCyan.copy(alpha = if (useRealBlur) 0.10f else 0.05f),
                                Color.Transparent
                            )
                        )
                    )
            )
            // Center-right Indigo / Violet glow
            Box(
                modifier = Modifier
                    .size(380.dp)
                    .align(Alignment.CenterEnd)
                    .offset(x = 120.dp, y = (-60).dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                GlassAuroraIndigo.copy(alpha = if (useRealBlur) 0.28f else 0.15f),
                                GlassAuroraViolet.copy(alpha = if (useRealBlur) 0.10f else 0.05f),
                                Color.Transparent
                            )
                        )
                    )
            )
            // Bottom-left subtle Emerald / Cyan reflection
            Box(
                modifier = Modifier
                    .size(320.dp)
                    .align(Alignment.BottomStart)
                    .offset(x = (-70).dp, y = 100.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                VerifiedEmerald.copy(alpha = if (useRealBlur) 0.18f else 0.09f),
                                BroadcastCyan.copy(alpha = if (useRealBlur) 0.06f else 0.03f),
                                Color.Transparent
                            )
                        )
                    )
            )
        }

        // Gentle dark scrim so text contrast remains crisp above the aurora glow
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF050811).copy(alpha = 0.22f))
        )

        content()
    }
}

/** Diagonal specular rim border simulating light catching frosted glass edges. */
fun glassBorderBrush(
    accent: Color = BroadcastCyan,
    topAlpha: Float = 0.28f,
    accentAlpha: Float = 0.16f
): Brush = Brush.linearGradient(
    colors = listOf(
        Color.White.copy(alpha = topAlpha),
        Color.White.copy(alpha = 0.06f),
        accent.copy(alpha = accentAlpha)
    )
)

/** Subtle translucent vertical sheen fill for frosted glass cards and panels. */
fun glassFillBrush(
    topColor: Color = GlassFillTop,
    bottomColor: Color = GlassFillBottom
): Brush = Brush.verticalGradient(
    colors = listOf(topColor, bottomColor)
)

fun glassBorderStroke(
    width: Dp = 1.dp,
    accent: Color = BroadcastCyan,
    focused: Boolean = false
): BorderStroke = if (focused) {
    BorderStroke(width, accent)
} else {
    BorderStroke(width, glassBorderBrush(accent = accent))
}

fun Modifier.frostedGlass(
    shape: Shape = RoundedCornerShape(18.dp),
    topColor: Color = GlassFillTop,
    bottomColor: Color = GlassFillBottom,
    borderColor: Color? = null,
    borderWidth: Dp = 1.dp
): Modifier = this
    .clip(shape)
    .background(brush = glassFillBrush(topColor, bottomColor), shape = shape)
    .border(
        width = borderWidth,
        brush = if (borderColor != null) {
            Brush.linearGradient(listOf(borderColor, borderColor))
        } else {
            glassBorderBrush()
        },
        shape = shape
    )
