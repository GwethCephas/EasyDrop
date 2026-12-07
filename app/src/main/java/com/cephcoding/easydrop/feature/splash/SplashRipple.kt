package com.cephcoding.easydrop.feature.splash

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

@Composable
fun SplashRipple(
    progress: Float,
    modifier: Modifier = Modifier,
    ringCount: Int = 3,
    color: Color = MaterialTheme.colorScheme.primary
) {
    Canvas(modifier = modifier) {
        if (progress <= 0f) return@Canvas
        val maxRadius = size.minDimension / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        repeat(ringCount) { ringIndex ->
            val stagger = ringIndex / ringCount.toFloat() * 0.4f
            val ringProgress = ((progress - stagger) / (1f - stagger)).coerceIn(0f, 1f)
            if (ringProgress <= 0f) return@repeat
            drawCircle(
                color = color,
                radius = maxRadius * ringProgress,
                center = center,
                alpha = (1f - ringProgress) * 0.5f,
                style = Stroke(width = 2.dp.toPx())
            )
        }
    }
}
