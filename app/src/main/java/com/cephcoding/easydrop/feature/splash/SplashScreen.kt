package com.cephcoding.easydrop.feature.splash

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cephcoding.easydrop.R
import com.cephcoding.easydrop.core.designsystem.theme.EasyDropMotion
import com.cephcoding.easydrop.core.designsystem.theme.EasyDropSpacing
import com.cephcoding.easydrop.core.designsystem.theme.rememberReducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SplashScreen(
    onFinished: () -> Unit,
    reducedMotion: Boolean = rememberReducedMotion()
) {
    BackHandler(enabled = true) {}

    val dropOffsetY = remember { Animatable(-48f) }
    val dropScale = remember { Animatable(0f) }
    val squashX = remember { Animatable(1f) }
    val squashY = remember { Animatable(1f) }
    val rippleProgress = remember { Animatable(0f) }
    val letterProgress = remember { List(SPLASH_WORDMARK.length) { Animatable(0f) } }
    val taglineAlpha = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        if (reducedMotion) {
            dropOffsetY.snapTo(0f)
            dropScale.snapTo(1f)
            rippleProgress.snapTo(1f)
            letterProgress.forEach { it.snapTo(1f) }
            taglineAlpha.snapTo(1f)
            delay(SplashTimings.REDUCED_MOTION_TOTAL_MILLIS)
            onFinished()
            return@LaunchedEffect
        }

        launch {
            dropOffsetY.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium)
            )
        }
        launch {
            dropScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium)
            )
        }
        delay(SplashTimings.DROP_ENTRANCE_END)

        launch {
            squashX.animateTo(1.12f, tween(70))
            squashX.animateTo(1f, tween(180))
        }
        launch {
            squashY.animateTo(0.85f, tween(70))
            squashY.animateTo(1f, tween(180))
        }
        launch {
            rippleProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween((SplashTimings.RIPPLE_END - SplashTimings.DROP_ENTRANCE_END).toInt())
            )
        }
        delay(SplashTimings.RIPPLE_END - SplashTimings.DROP_ENTRANCE_END)

        letterProgress.forEachIndexed { index, letter ->
            launch {
                delay(index * SplashTimings.WORDMARK_LETTER_STAGGER_MILLIS)
                letter.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
                )
            }
        }
        delay(SplashTimings.WORDMARK_END - SplashTimings.RIPPLE_END)

        taglineAlpha.animateTo(1f, tween(EasyDropMotion.STANDARD_MILLIS))
        delay(SplashTimings.TOTAL - SplashTimings.WORDMARK_END - EasyDropMotion.STANDARD_MILLIS)

        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(modifier = Modifier.size(160.dp), contentAlignment = Alignment.Center) {
                SplashRipple(progress = rippleProgress.value)
                SplashDrop(
                    offsetY = dropOffsetY.value,
                    scaleX = dropScale.value * squashX.value,
                    scaleY = dropScale.value * squashY.value
                )
            }
            Spacer(modifier = Modifier.height(EasyDropSpacing.large))
            SplashWordmark(letterProgress = letterProgress.map { it.value })
            Spacer(modifier = Modifier.height(EasyDropSpacing.small))
            Text(
                text = stringResource(R.string.splash_tagline),
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 2.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.alpha(taglineAlpha.value)
            )
        }
    }
}
