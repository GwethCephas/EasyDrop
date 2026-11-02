package com.cephcoding.easydrop.core.transfer.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.cephcoding.easydrop.core.transfer.model.TransferState
import com.cephcoding.easydrop.core.transfer.model.TransferStateMachine
import kotlinx.coroutines.flow.Flow

@Dao
interface TransferDao {

    @Query("SELECT * FROM transfers WHERE state NOT IN ('COMPLETED', 'FAILED', 'CANCELLED')")
    fun observeActive(): Flow<List<TransferEntity>>

    @Query("SELECT * FROM transfers ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<TransferEntity>>

    @Query("SELECT * FROM transfers WHERE transferId = :id")
    suspend fun find(id: String): TransferEntity?

    @Insert
    suspend fun insert(entity: TransferEntity)

    @Query("UPDATE transfers SET committedBytes = :bytes, committedChunkCount = :count, updatedAt = :now WHERE transferId = :id")
    suspend fun updateProgress(id: String, bytes: Long, count: Int, now: Long)

    /** Unconditional progress overwrite — only the startup reconciler may call this, never the live chunk path. */
    @Query("UPDATE transfers SET committedBytes = :bytes, committedChunkCount = :count WHERE transferId = :id")
    suspend fun forceProgress(id: String, bytes: Long, count: Int)

    @Query("UPDATE transfers SET state = :state, failureReason = :reason, updatedAt = :now WHERE transferId = :id")
    suspend fun updateState(id: String, state: String, reason: String?, now: Long)

    @Query("UPDATE transfers SET destinationUri = :uri, updatedAt = :now WHERE transferId = :id")
    suspend fun updateDestinationUri(id: String, uri: String, now: Long)

    @Upsert
    suspend fun upsertPeerBinding(entity: PeerBindingEntity)

    @Query("SELECT * FROM peer_bindings WHERE peerDeviceId = :peerId")
    suspend fun findPeerBinding(peerId: String): PeerBindingEntity?

    @Query("SELECT * FROM peer_bindings WHERE tokenHash = :hash LIMIT 1")
    suspend fun findPeerBindingByTokenHash(hash: String): PeerBindingEntity?

    @Upsert
    suspend fun upsertPeerSession(entity: PeerSessionEntity)

    @Query("SELECT * FROM peer_sessions WHERE sessionId = :sessionId")
    suspend fun findPeerSession(sessionId: String): PeerSessionEntity?

    @Query("SELECT * FROM peer_sessions WHERE peerDeviceId = :peerDeviceId ORDER BY establishedAt DESC LIMIT 1")
    suspend fun findLatestPeerSessionForDevice(peerDeviceId: String): PeerSessionEntity?

    /**
     * Commits a chunk's progress only if the transfer is still TRANSFERRING — guards against a
     * race with a concurrent cancel/pause. Returns false (not an exception) on an illegal state,
     * so callers can decide how to react rather than crashing the receive pipeline.
     */
    @Transaction
    suspend fun commitChunk(id: String, newCommittedBytes: Long, newChunkCount: Int, now: Long): Boolean {
        val current = find(id) ?: return false
        if (current.state != "TRANSFERRING") return false
        updateProgress(id, newCommittedBytes, newChunkCount, now)
        return true
    }

    /**
     * Applies a state transition only if it's legal per [TransferStateMachine] from the *currently
     * persisted* state — the database is the sole authority on this after process death, so this
     * check must be re-run here against the real row, not just trusted from an in-memory caller.
     */
    @Transaction
    suspend fun transitionState(id: String, next: TransferState, failureReason: String?, now: Long): Boolean {
        val current = find(id) ?: return false
        val currentState = TransferState.valueOf(current.state)
        if (!TransferStateMachine.isValidTransition(currentState, next)) return false
        updateState(id, next.name, failureReason, now)
        return true
    }
}
