package com.cephcoding.easydrop.core.designsystem.component

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
fun ConfirmationDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    dismissLabel: String? = null,
    leadingContent: (@Composable () -> Unit)? = null
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = leadingContent,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            PrimaryButton(text = confirmLabel, onClick = onConfirm)
        },
        dismissButton = dismissLabel?.let {
            { SecondaryButton(text = it, onClick = onDismiss) }
        },
        modifier = modifier
    )
}
