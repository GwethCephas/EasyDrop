package com.cephcoding.easydrop.core.designsystem.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.cephcoding.easydrop.core.designsystem.theme.EasyDropSpacing

@Composable
fun TransferProgressBar(
    progressFraction: Float,
    modifier: Modifier = Modifier,
    detailText: String? = null
) {
    Column(modifier = modifier) {
        LinearProgressIndicator(
            progress = { progressFraction.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth()
        )
        if (detailText != null) {
            Spacer(modifier = Modifier.height(EasyDropSpacing.extraSmall))
            Text(
                text = detailText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
