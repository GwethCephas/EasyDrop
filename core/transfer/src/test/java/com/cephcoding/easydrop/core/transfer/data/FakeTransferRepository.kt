package com.cephcoding.easydrop.core.transfer.data

import com.cephcoding.easydrop.core.transfer.model.PeerBinding
import com.cephcoding.easydrop.core.transfer.model.PeerSession
import com.cephcoding.easydrop.core.transfer.model.Transfer
import com.cephcoding.easydrop.core.transfer.model.TransferState
import com.cephcoding.easydrop.core.transfer.model.TransferStateMachine
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val TERMINAL_STATES = setOf(TransferState.COMPLETED, TransferState.FAILED, TransferState.CANCELLED)

/**
 * Real [TransferRepository] implementations (Room) serialize writes through a transactional
 * database connection. This fake's backing [state] is a plain read-current/compute/write-back
 * pattern on [MutableStateFlow.value], which is not atomic — two genuinely concurrent callers (e.g.
 * two in-flight sends whose network I/O resumes on different real threads, as real sockets do, not
 * just different coroutines cooperating on one thread) can race: both read the same base map, both
 * compute an update from it, and whichever writes back last silently discards the other's — a lost
 * update. [mutex] serializes every state-mutating method so this fake matches Room's actual
 * durability guarantee rather than only an illusion of it that happens to hold on a single thread.
 */
class FakeTransferRepository : TransferRepository {

    private val state = MutableStateFlow<Map<String, Transfer>>(emptyMap())
    private val mutex = Mutex()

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

    override suspend fun insert(transfer: Transfer) = mutex.withLock {
        state.value = state.value + (transfer.transferId to transfer)
    }

    override suspend fun commitChunk(transferId: String, committedBytes: Long, committedChunkCount: Int): Boolean = mutex.withLock {
        val current = state.value[transferId] ?: return@withLock false
        if (current.state != TransferState.TRANSFERRING) return@withLock false
        commitChunkCalls += transferId to committedBytes
        state.value = state.value + (transferId to current.copy(committedBytes = committedBytes))
        true
    }

    override suspend fun transitionState(
        transferId: String,
        next: TransferState,
        failureReason: String?
    ): Boolean = mutex.withLock {
        val current = state.value[transferId] ?: return@withLock false
        if (!TransferStateMachine.isValidTransition(current.state, next)) return@withLock false
        transitionCalls += transferId to next
        state.value = state.value + (transferId to current.copy(state = next, failureReason = failureReason))
        true
    }

    override suspend fun updateDestinationUri(transferId: String, destinationUri: String) = mutex.withLock {
        val current = state.value[transferId] ?: return@withLock
        state.value = state.value + (transferId to current.copy(destinationUri = destinationUri))
    }

    override suspend fun forceProgress(transferId: String, committedBytes: Long, committedChunkCount: Int) = mutex.withLock {
        forceProgressCalls += Triple(transferId, committedBytes, committedChunkCount)
        val current = state.value[transferId] ?: return@withLock
        state.value = state.value + (transferId to current.copy(committedBytes = committedBytes))
    }

    override suspend fun upsertPeerBinding(binding: PeerBinding) = Unit
    override suspend fun findPeerBinding(peerDeviceId: String): PeerBinding? = null
    override suspend fun findPeerBindingByTokenHash(tokenHash: String): PeerBinding? = null

    private val peerSessions = ConcurrentHashMap<String, PeerSession>()

    override suspend fun upsertPeerSession(session: PeerSession) {
        peerSessions[session.sessionId] = session
    }

    override suspend fun findPeerSession(sessionId: String): PeerSession? = peerSessions[sessionId]

    override suspend fun findLatestPeerSessionForDevice(peerDeviceId: String): PeerSession? =
        peerSessions.values.filter { it.peerDeviceId == peerDeviceId }.maxByOrNull { it.establishedAt }
}
