package com.cephcoding.easydrop.core.transfer.data

import com.cephcoding.easydrop.core.transfer.model.PeerBinding
import com.cephcoding.easydrop.core.transfer.model.PeerSession
import com.cephcoding.easydrop.core.transfer.model.Transfer
import com.cephcoding.easydrop.core.transfer.model.TransferState
import com.cephcoding.easydrop.core.transfer.model.TransferStateMachine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map

private val TERMINAL_STATES = setOf(TransferState.COMPLETED, TransferState.FAILED, TransferState.CANCELLED)

class FakeTransferRepository : TransferRepository {

    private val state = MutableStateFlow<Map<String, Transfer>>(emptyMap())

    val forceProgressCalls = mutableListOf<Triple<String, Long, Int>>()
    val transitionCalls = mutableListOf<Pair<String, TransferState>>()
    val commitChunkCalls = mutableListOf<Pair<String, Long>>()

    fun seed(transfer: Transfer) {
        state.value = state.value + (transfer.transferId to transfer)
    }

    override fun observeActive(): Flow<List<Transfer>> =
        state.asStateFlow().map { it.values.filterNot { t -> t.state in TERMINAL_STATES } }

    override fun observeAll(): Flow<List<Transfer>> = state.asStateFlow().map { it.values.toList() }

    override suspend fun find(transferId: String): Transfer? = state.value[transferId]

    override suspend fun insert(transfer: Transfer) {
        state.value = state.value + (transfer.transferId to transfer)
    }

    override suspend fun commitChunk(transferId: String, committedBytes: Long, committedChunkCount: Int): Boolean {
        val current = state.value[transferId] ?: return false
        if (current.state != TransferState.TRANSFERRING) return false
        commitChunkCalls += transferId to committedBytes
        state.value = state.value + (transferId to current.copy(committedBytes = committedBytes))
        return true
    }

    override suspend fun transitionState(
        transferId: String,
        next: TransferState,
        failureReason: String?
    ): Boolean {
        val current = state.value[transferId] ?: return false
        if (!TransferStateMachine.isValidTransition(current.state, next)) return false
        transitionCalls += transferId to next
        state.value = state.value + (transferId to current.copy(state = next, failureReason = failureReason))
        return true
    }

    override suspend fun updateDestinationUri(transferId: String, destinationUri: String) {
        val current = state.value[transferId] ?: return
        state.value = state.value + (transferId to current.copy(destinationUri = destinationUri))
    }

    override suspend fun forceProgress(transferId: String, committedBytes: Long, committedChunkCount: Int) {
        forceProgressCalls += Triple(transferId, committedBytes, committedChunkCount)
        val current = state.value[transferId] ?: return
        state.value = state.value + (transferId to current.copy(committedBytes = committedBytes))
    }

    override suspend fun upsertPeerBinding(binding: PeerBinding) = Unit
    override suspend fun findPeerBinding(peerDeviceId: String): PeerBinding? = null
    override suspend fun findPeerBindingByTokenHash(tokenHash: String): PeerBinding? = null

    private val peerSessions = mutableMapOf<String, PeerSession>()

    override suspend fun upsertPeerSession(session: PeerSession) {
        peerSessions[session.sessionId] = session
    }

    override suspend fun findPeerSession(sessionId: String): PeerSession? = peerSessions[sessionId]

    override suspend fun findLatestPeerSessionForDevice(peerDeviceId: String): PeerSession? =
        peerSessions.values.filter { it.peerDeviceId == peerDeviceId }.maxByOrNull { it.establishedAt }
}
