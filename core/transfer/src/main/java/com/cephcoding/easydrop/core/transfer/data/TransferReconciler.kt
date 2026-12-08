package com.cephcoding.easydrop.core.transfer.data

import com.cephcoding.easydrop.core.transfer.model.Transfer
import com.cephcoding.easydrop.core.transfer.model.TransferDirection
import com.cephcoding.easydrop.core.transfer.model.TransferState
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.flow.first

/**
 * Runs once at app startup, before any transfer is allowed to resume. The database is the sole
 * authority on committed progress after a process death — this never trusts on-disk staging-file
 * length upward against [Transfer.committedBytes], only ever downward (truncating bytes the
 * crashed process wrote but never durably committed). See ChunkReceiver's write-then-fsync-then
 * -commit ordering: a crash between fsync and the DB commit is exactly what this reconciles.
 */
class TransferReconciler(
    private val repository: TransferRepository
) {

    suspend fun reconcile() {
        val active = repository.observeActive().first()
        for (transfer in active) {
            when (transfer.state) {
                TransferState.TRANSFERRING,
                TransferState.PAUSED,
                TransferState.RETRYING -> reconcileInFlight(transfer)

                TransferState.INTERRUPTED -> reconcileInFlight(transfer, alreadyInterrupted = true)

                // Never started anything (no connection attempt, no bytes) — the next queue pass
                // picks it up fresh, nothing was actually interrupted.
                TransferState.QUEUED -> Unit

                TransferState.CONNECTING,
                TransferState.AWAITING_ACCEPTANCE -> markInterrupted(transfer)

                // All bytes are already on disk at this point — the fix is to re-run verification,
                // not to interrupt (VERIFYING has no -> INTERRUPTED edge in the state machine
                // anyway). Re-triggering the actual hash recompute is TransferEngine's job at
                // startup, not the reconciler's; this just leaves the row as-is for it to find.
                TransferState.VERIFYING -> Unit

                TransferState.COMPLETED,
                TransferState.FAILED,
                TransferState.CANCELLED -> Unit // excluded by observeActive(), defensive no-op
            }
        }
    }

    private suspend fun reconcileInFlight(transfer: Transfer, alreadyInterrupted: Boolean = false) {
        if (transfer.direction == TransferDirection.RECEIVE) {
            val reconciled = reconcileReceiveStaging(transfer)
            if (!reconciled) return // already moved to FAILED
            resumeReceiveAfterReconciliation(transfer, alreadyInterrupted)
            return
        }
        if (!alreadyInterrupted) {
            markInterrupted(transfer)
        }
    }

    /**
     * Unlike SEND — where resuming re-opens an outbound connection, something worth gating behind
     * an explicit user/engine action — resuming a RECEIVE transfer only flips a local flag and
     * starts nothing: there's no connection to open, no consent to re-ask (an un-accepted transfer
     * never reaches this method; see [reconcile]'s AWAITING_ACCEPTANCE branch). Stopping at
     * INTERRUPTED and waiting for a caller to invoke [com.cephcoding.easydrop.core.transfer.engine.TransferEngine.resume]
     * left incoming transfers permanently stuck after a receiver-side restart: the sender's own
     * resume attempts re-query this device's `/transfer/create`, which just echoes back whatever
     * state this row is actually in — echoing INTERRUPTED forever, since nothing here ever moved it
     * off that state. Carrying it straight through to TRANSFERRING is what makes the sender's
     * reconnect-and-resume converge instead of stalling.
     */
    private suspend fun resumeReceiveAfterReconciliation(transfer: Transfer, alreadyInterrupted: Boolean) {
        if (!alreadyInterrupted && !repository.transitionState(transfer.transferId, TransferState.INTERRUPTED)) return
        if (!repository.transitionState(transfer.transferId, TransferState.RETRYING)) return
        repository.transitionState(transfer.transferId, TransferState.TRANSFERRING)
    }

    /** Returns false if the transfer was failed outright (missing staging data). */
    private suspend fun reconcileReceiveStaging(transfer: Transfer): Boolean {
        val path = transfer.stagingPath
        val file = path?.let(::File)
        if (file == null || !file.exists()) {
            markFailed(transfer, "staging_missing")
            return false
        }

        val actualLength = file.length()
        val committed = transfer.committedBytes
        val chunkSize = transfer.metadata.chunkSizeBytes

        when {
            actualLength > committed -> {
                RandomAccessFile(file, "rw").use { it.setLength(committed) }
            }
            actualLength < committed -> {
                val clampedChunkCount = if (chunkSize > 0) (actualLength / chunkSize).toInt() else 0
                repository.forceProgress(transfer.transferId, actualLength, clampedChunkCount)
            }
        }
        return true
    }

    private suspend fun markInterrupted(transfer: Transfer) {
        repository.transitionState(transfer.transferId, TransferState.INTERRUPTED)
    }

    private suspend fun markFailed(transfer: Transfer, reason: String) {
        repository.transitionState(transfer.transferId, TransferState.FAILED, reason)
    }
}
