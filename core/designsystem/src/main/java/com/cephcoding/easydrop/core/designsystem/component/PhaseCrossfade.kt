package com.cephcoding.easydrop.core.designsystem.component

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

private data class Phased<T>(val value: T, val phase: Any?) {
    override fun equals(other: Any?) = other is Phased<*> && phase == other.phase
    override fun hashCode() = phase.hashCode()
}

/**
 * [Crossfade] keyed on [phaseOf] rather than on [state] itself, so a sealed UI-state whose payload
 * mutates frequently (e.g. transfer progress) doesn't retrigger the fade on every emission — the fade
 * only plays when the phase actually changes. [content] still always receives the snapshot of [state]
 * that was current when that particular crossfade target was set, preserving Crossfade's normal
 * outgoing/incoming correctness during an active transition.
 */
@Composable
fun <T> PhaseCrossfade(
    state: T,
    phaseOf: (T) -> Any?,
    modifier: Modifier = Modifier,
    animationSpec: FiniteAnimationSpec<Float> = tween(),
    label: String = "PhaseCrossfade",
    content: @Composable (T) -> Unit
) {
    Crossfade(
        targetState = Phased(state, phaseOf(state)),
        modifier = modifier,
        animationSpec = animationSpec,
        label = label
    ) { phased -> content(phased.value) }
}
