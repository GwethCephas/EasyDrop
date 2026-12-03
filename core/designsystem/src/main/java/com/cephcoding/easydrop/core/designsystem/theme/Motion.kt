package com.cephcoding.easydrop.core.designsystem.theme

import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

object EasyDropMotion {
    const val FAST_MILLIS = 150
    const val STANDARD_MILLIS = 300
    const val SLOW_MILLIS = 500
}

/**
 * Reflects the system-level "remove animations" accessibility setting (Settings.Global.ANIMATOR_DURATION_SCALE == 0).
 * Compose's animate*As State APIs don't honor this automatically, so callers that run continuous/entrance
 * animations should check this and degrade to a static presentation when true.
 */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}
