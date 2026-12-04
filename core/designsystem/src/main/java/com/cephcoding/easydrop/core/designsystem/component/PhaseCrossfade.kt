package com.cephcoding.easydrop.core.designsystem.component

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

/**
 * [Crossfade] keyed on [phaseOf] rather than on [state] itself, so a sealed UI-state whose payload
 * mutates frequently (e.g. transfer progress) doesn't retrigger the fade on every emission — the fade
 * only plays when the phase actually changes. While settled on a phase, [content] always reflects the
 * latest [state], even though the phase hasn't changed; only the content fading *out* during an active
 * transition keeps the frozen snapshot it had right before the phase changed, preserving Crossfade's
 * normal outgoing/incoming correctness.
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
    val phase = phaseOf(state)
    var previousPhase by remember { mutableStateOf(phase) }
    var previousPhaseState by remember { mutableStateOf(state) }
    val outgoingSnapshot = if (phase == previousPhase) state else previousPhaseState

    SideEffect {
        previousPhase = phase
        previousPhaseState = state
    }

    Crossfade(
        targetState = phase,
        modifier = modifier,
        animationSpec = animationSpec,
        label = label
    ) { contentPhase -> content(if (contentPhase == phase) state else outgoingSnapshot) }
}
