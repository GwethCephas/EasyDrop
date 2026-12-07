package com.cephcoding.easydrop.feature.splash

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

internal const val SPLASH_WORDMARK = "EasyDrop"
private const val EASY_LENGTH = 4

@Composable
fun SplashWordmark(
    letterProgress: List<Float>,
    modifier: Modifier = Modifier
) {
    Row(modifier = modifier) {
        SPLASH_WORDMARK.forEachIndexed { index, letter ->
            val progress = letterProgress.getOrElse(index) { 1f }
            Text(
                text = letter.toString(),
                style = MaterialTheme.typography.displaySmall,
                color = if (index < EASY_LENGTH) {
                    MaterialTheme.colorScheme.onBackground
                } else {
                    MaterialTheme.colorScheme.primary
                },
                modifier = Modifier.graphicsLayer {
                    alpha = progress
                    translationY = (1f - progress) * 12.dp.toPx()
                }
            )
        }
    }
}
