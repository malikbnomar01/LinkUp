package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.ui.theme.DarkPrimaryBackground
import com.example.util.LocalAppPreferences
import com.example.util.LocalDevicePerformanceProfile
import kotlin.math.sin

@Composable
fun BackgroundAtmosphere(modifier: Modifier = Modifier) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val prefs = LocalAppPreferences.current
    val perfProfile = LocalDevicePerformanceProfile.current
    val accentColor = prefs.accentColor
    val bgDrawable = if (isDark) R.drawable.bg_linkup_dark else R.drawable.bg_linkup_light

    val context = LocalContext.current
    val overlayBrush = remember(isDark) {
        if (isDark) {
            Brush.verticalGradient(
                listOf(
                    Color(0x66030914),
                    Color(0x99030914),
                    Color(0xCC030914)
                )
            )
        } else {
            Brush.verticalGradient(
                listOf(
                    Color(0x40FFFFFF),
                    Color(0x66EFF9FF),
                    Color(0xAAEFF9FF)
                )
            )
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AsyncImage(
            model = remember(bgDrawable, perfProfile.backgroundArtworkMaxPx, perfProfile.preferRgb565) {
                ImageRequest.Builder(context)
                    .data(bgDrawable)
                    .size(perfProfile.backgroundArtworkMaxPx)
                    .allowRgb565(perfProfile.preferRgb565)
                    .crossfade(false)
                    .build()
            },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        if (prefs.animatedWavesEnabled && prefs.animationsEnabled && perfProfile.enableComplexAnimations) {
            val transition = rememberInfiniteTransition(label = "bg_waves")
            val phase by transition.animateFloat(
                initialValue = 0f,
                targetValue = (2 * Math.PI).toFloat(),
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 7000, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "wave_phase"
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val width = size.width
                        val height = size.height
                        val reusablePath = Path()
                        val strokeStyle = Stroke(width = 2.5f)
                        val waveColor = accentColor.copy(alpha = if (isDark) 0.14f else 0.10f)
                        val radialCenter = Offset(width * 0.85f, height * 0.15f)
                        val radialRadius = (width * 0.45f).coerceAtLeast(1f)
                        val radialBrush = Brush.radialGradient(
                            colors = listOf(
                                accentColor.copy(alpha = if (isDark) 0.16f else 0.08f),
                                Color.Transparent
                            ),
                            center = radialCenter,
                            radius = radialRadius
                        )
                        val baseHeight = height * 0.28f
                        val safeWidth = width.coerceAtLeast(1f)

                        onDrawBehind {
                            reusablePath.reset()
                            reusablePath.moveTo(0f, baseHeight)
                            var x = 0f
                            while (x <= width) {
                                val y = baseHeight + sin((x / safeWidth) * 2.5f * Math.PI + phase).toFloat() * 18f
                                reusablePath.lineTo(x, y)
                                x += 24f
                            }
                            drawPath(
                                path = reusablePath,
                                color = waveColor,
                                style = strokeStyle
                            )
                            drawCircle(
                                brush = radialBrush,
                                radius = radialRadius,
                                center = radialCenter
                            )
                        }
                    }
            )
        }

        // Subtle gradient overlay to ensure UI elements and cards have optimal readability
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(overlayBrush)
        )
    }
}
