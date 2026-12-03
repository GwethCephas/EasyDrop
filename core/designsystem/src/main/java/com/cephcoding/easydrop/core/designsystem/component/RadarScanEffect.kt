package com.cephcoding.easydrop.core.designsystem.component

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.cephcoding.easydrop.core.designsystem.theme.rememberReducedMotion

private const val RADAR_PERIOD_MILLIS = 2000

@Composable
fun RadarScanEffect(
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    ringColor: Color = MaterialTheme.colorScheme.primary,
    ringCount: Int = 3,
    reducedMotion: Boolean = rememberReducedMotion()
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (reducedMotion) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val maxRadius = size.minDimension / 2f
                drawCircle(
                    color = ringColor,
                    radius = maxRadius,
                    center = Offset(size.width / 2f, size.height / 2f),
                    alpha = 0.3f,
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        } else {
            val infiniteTransition = rememberInfiniteTransition(label = "radarScan")
            val progress by infiniteTransition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = RADAR_PERIOD_MILLIS, easing = LinearEasing)
                ),
                label = "radarProgress"
            )
            Canvas(modifier = Modifier.fillMaxSize()) {
                val maxRadius = size.minDimension / 2f
                val minRadius = maxRadius * 0.2f
                val center = Offset(size.width / 2f, size.height / 2f)
                repeat(ringCount) { ringIndex ->
                    val phase = (progress + ringIndex / ringCount.toFloat()) % 1f
                    val radius = minRadius + (maxRadius - minRadius) * phase
                    drawCircle(
                        color = ringColor,
                        radius = radius,
                        center = center,
                        alpha = (1f - phase).coerceIn(0f, 1f),
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }
        }
        if (icon != null) {
            Icon(imageVector = icon, contentDescription = null, tint = ringColor)
        }
    }
}
