package com.cephcoding.easydrop.feature.transfer

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.cephcoding.easydrop.R
import com.cephcoding.easydrop.core.designsystem.component.StatusTone
import com.cephcoding.easydrop.core.transfer.model.TransferState
import kotlin.math.ln
import kotlin.math.pow

fun formatFileSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    val exponent = (ln(bytes.toDouble()) / ln(1024.0)).toInt().coerceIn(1, units.size)
    val value = bytes / 1024.0.pow(exponent.toDouble())
    return "%.1f %s".format(value, units[exponent - 1])
}

@Composable
fun transferStateLabel(state: TransferState): String = stringResource(
    when (state) {
        TransferState.QUEUED -> R.string.transfer_state_queued
        TransferState.CONNECTING -> R.string.transfer_state_connecting
        TransferState.AWAITING_ACCEPTANCE -> R.string.transfer_state_awaiting_acceptance
        TransferState.TRANSFERRING -> R.string.transfer_state_transferring
        TransferState.PAUSED -> R.string.transfer_state_paused
        TransferState.INTERRUPTED -> R.string.transfer_state_interrupted
        TransferState.RETRYING -> R.string.transfer_state_retrying
        TransferState.VERIFYING -> R.string.transfer_state_verifying
        TransferState.COMPLETED -> R.string.transfer_state_completed
        TransferState.FAILED -> R.string.transfer_state_failed
        TransferState.CANCELLED -> R.string.transfer_state_cancelled
    }
)

fun transferStateTone(state: TransferState): StatusTone = when (state) {
    TransferState.COMPLETED -> StatusTone.SUCCESS
    TransferState.FAILED -> StatusTone.ERROR
    TransferState.CANCELLED -> StatusTone.NEUTRAL
    TransferState.PAUSED, TransferState.INTERRUPTED -> StatusTone.WARNING
    TransferState.TRANSFERRING, TransferState.VERIFYING -> StatusTone.INFO
    TransferState.QUEUED, TransferState.CONNECTING, TransferState.AWAITING_ACCEPTANCE, TransferState.RETRYING -> StatusTone.NEUTRAL
}

val PAUSABLE_TRANSFER_STATES = setOf(TransferState.TRANSFERRING)
val RESUMABLE_TRANSFER_STATES = setOf(TransferState.PAUSED, TransferState.INTERRUPTED)
val CANCELLABLE_TRANSFER_STATES = setOf(
    TransferState.QUEUED, TransferState.CONNECTING, TransferState.AWAITING_ACCEPTANCE,
    TransferState.TRANSFERRING, TransferState.PAUSED, TransferState.INTERRUPTED, TransferState.RETRYING
)

@Composable
fun transferResumeOrRetryLabel(state: TransferState): String = stringResource(
    if (state == TransferState.PAUSED) R.string.transfer_action_resume else R.string.transfer_action_retry
)
