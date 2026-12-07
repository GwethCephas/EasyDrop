package com.cephcoding.easydrop.feature.splash

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

@Composable
fun SplashDrop(
    offsetY: Float,
    scaleX: Float,
    scaleY: Float,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary
) {
    Icon(
        imageVector = Icons.Filled.WaterDrop,
        contentDescription = null,
        tint = tint,
        modifier = modifier
            .size(56.dp)
            .graphicsLayer {
                translationY = offsetY
                this.scaleX = scaleX
                this.scaleY = scaleY
            }
    )
}
