package com.cephcoding.easydrop.core.designsystem.component

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.unit.dp
import com.cephcoding.easydrop.core.designsystem.theme.EasyDropMotion
import com.cephcoding.easydrop.core.designsystem.theme.EasyDropSpacing
import com.cephcoding.easydrop.core.designsystem.theme.extendedColors

/** Generic status tones — callers map their own domain states onto these rather than this module knowing about any specific domain. */
enum class StatusTone { NEUTRAL, INFO, SUCCESS, WARNING, ERROR }

@Composable
fun StatusChip(
    label: String,
    tone: StatusTone,
    modifier: Modifier = Modifier
) {
    AnimatedContent(
        targetState = tone,
        transitionSpec = {
            fadeIn(tween(EasyDropMotion.FAST_MILLIS)) togetherWith fadeOut(tween(EasyDropMotion.FAST_MILLIS))
        },
        label = "statusChipTone",
        modifier = modifier
    ) { animatedTone ->
        val containerColor = when (animatedTone) {
            StatusTone.NEUTRAL -> MaterialTheme.colorScheme.surfaceVariant
            StatusTone.INFO -> MaterialTheme.colorScheme.primaryContainer
            StatusTone.SUCCESS -> MaterialTheme.extendedColors.successContainer
            StatusTone.WARNING -> MaterialTheme.colorScheme.secondaryContainer
            StatusTone.ERROR -> MaterialTheme.colorScheme.errorContainer
        }
        val contentColor = when (animatedTone) {
            StatusTone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
            StatusTone.INFO -> MaterialTheme.colorScheme.onPrimaryContainer
            StatusTone.SUCCESS -> MaterialTheme.extendedColors.onSuccessContainer
            StatusTone.WARNING -> MaterialTheme.colorScheme.onSecondaryContainer
            StatusTone.ERROR -> MaterialTheme.colorScheme.onErrorContainer
        }
        Surface(
            color = containerColor,
            contentColor = contentColor,
            shape = MaterialTheme.shapes.extraSmall,
            modifier = Modifier.animateContentSize(tween(EasyDropMotion.FAST_MILLIS))
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = EasyDropSpacing.small, vertical = EasyDropSpacing.extraSmall)
            ) {
                if (animatedTone == StatusTone.SUCCESS) {
                    val checkScale = remember { Animatable(0f) }
                    LaunchedEffect(Unit) {
                        checkScale.animateTo(1f, animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy))
                    }
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        modifier = Modifier
                            .size(14.dp)
                            .scale(checkScale.value)
                            .padding(end = EasyDropSpacing.extraSmall)
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}
