package com.cephcoding.easydrop.core.transfer.data

import com.cephcoding.easydrop.core.transfer.model.PeerBinding
import com.cephcoding.easydrop.core.transfer.model.PeerSession
import com.cephcoding.easydrop.core.transfer.model.Transfer
import com.cephcoding.easydrop.core.transfer.model.TransferState
import kotlinx.coroutines.flow.Flow

interface TransferRepository {
    fun observeActive(): Flow<List<Transfer>>
    fun observeAll(): Flow<List<Transfer>>
    suspend fun find(transferId: String): Transfer?
    suspend fun insert(transfer: Transfer)

    /** Returns false if [transferId] isn't currently TRANSFERRING (e.g. raced a cancel). */
    suspend fun commitChunk(transferId: String, committedBytes: Long, committedChunkCount: Int): Boolean

    /** Returns false if [next] isn't a legal transition from the persisted state — never throws on an illegal edge. */
    suspend fun transitionState(
        transferId: String,
        next: TransferState,
        failureReason: String? = null
    ): Boolean

    suspend fun updateDestinationUri(transferId: String, destinationUri: String)

    /** Startup-reconciliation-only: overwrites progress unconditionally, bypassing the state check. */
    suspend fun forceProgress(transferId: String, committedBytes: Long, committedChunkCount: Int)

    suspend fun upsertPeerBinding(binding: PeerBinding)
    suspend fun findPeerBinding(peerDeviceId: String): PeerBinding?
    suspend fun findPeerBindingByTokenHash(tokenHash: String): PeerBinding?

    suspend fun upsertPeerSession(session: PeerSession)
    suspend fun findPeerSession(sessionId: String): PeerSession?
    suspend fun findLatestPeerSessionForDevice(peerDeviceId: String): PeerSession?
}
