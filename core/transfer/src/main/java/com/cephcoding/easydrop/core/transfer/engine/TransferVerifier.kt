package com.cephcoding.easydrop.core.transfer.engine

import com.cephcoding.easydrop.core.transfer.crypto.TransferHashing
import com.cephcoding.easydrop.core.transfer.data.TransferRepository
import com.cephcoding.easydrop.core.transfer.model.TransferState
import java.io.File

/**
 * Receiver-side only: the sender already knows its own file's hash (it declared
 * `expectedSha256` from its own source), so it never needs to re-verify — it just polls
 * `/progress` and syncs to whatever final state the receiver reports.
 *
 * Runs inline, synchronously, right after the chunk that completes a transfer is committed
 * (see TransferRoutes) — not deferred to a background job — so "never show COMPLETED before
 * verification finishes" is structurally true rather than a race to avoid.
 */
class TransferVerifier(private val repository: TransferRepository) {

    suspend fun verifyAndFinalize(transferId: String) {
        val transfer = repository.find(transferId) ?: return
        val stagingPath = transfer.stagingPath ?: return

        if (!repository.transitionState(transferId, TransferState.VERIFYING)) return

        val actualHash = TransferHashing.sha256HexOfFile(File(stagingPath))
        if (actualHash.equals(transfer.metadata.expectedSha256, ignoreCase = true)) {
            repository.transitionState(transferId, TransferState.COMPLETED)
        } else {
            repository.transitionState(transferId, TransferState.FAILED, "checksum_mismatch")
        }
    }
}
