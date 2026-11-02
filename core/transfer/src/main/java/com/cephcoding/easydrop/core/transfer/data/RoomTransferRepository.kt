package com.cephcoding.easydrop.core.transfer.data

import com.cephcoding.easydrop.core.transfer.model.PeerBinding
import com.cephcoding.easydrop.core.transfer.model.PeerSession
import com.cephcoding.easydrop.core.transfer.model.Transfer
import com.cephcoding.easydrop.core.transfer.model.TransferState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomTransferRepository(
    private val dao: TransferDao,
    private val now: () -> Long = System::currentTimeMillis
) : TransferRepository {

    override fun observeActive(): Flow<List<Transfer>> =
        dao.observeActive().map { entities -> entities.map { it.toDomain() } }

    override fun observeAll(): Flow<List<Transfer>> =
        dao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override suspend fun find(transferId: String): Transfer? = dao.find(transferId)?.toDomain()

    override suspend fun insert(transfer: Transfer) = dao.insert(transfer.toEntity())

    override suspend fun commitChunk(transferId: String, committedBytes: Long, committedChunkCount: Int): Boolean =
        dao.commitChunk(transferId, committedBytes, committedChunkCount, now())

    override suspend fun transitionState(
        transferId: String,
        next: TransferState,
        failureReason: String?
    ): Boolean = dao.transitionState(transferId, next, failureReason, now())

    override suspend fun updateDestinationUri(transferId: String, destinationUri: String) =
        dao.updateDestinationUri(transferId, destinationUri, now())

    override suspend fun forceProgress(transferId: String, committedBytes: Long, committedChunkCount: Int) =
        dao.forceProgress(transferId, committedBytes, committedChunkCount)

    override suspend fun upsertPeerBinding(binding: PeerBinding) = dao.upsertPeerBinding(binding.toEntity())

    override suspend fun findPeerBinding(peerDeviceId: String): PeerBinding? =
        dao.findPeerBinding(peerDeviceId)?.toDomain()

    override suspend fun findPeerBindingByTokenHash(tokenHash: String): PeerBinding? =
        dao.findPeerBindingByTokenHash(tokenHash)?.toDomain()

    override suspend fun upsertPeerSession(session: PeerSession) = dao.upsertPeerSession(session.toEntity())

    override suspend fun findPeerSession(sessionId: String): PeerSession? =
        dao.findPeerSession(sessionId)?.toDomain()

    override suspend fun findLatestPeerSessionForDevice(peerDeviceId: String): PeerSession? =
        dao.findLatestPeerSessionForDevice(peerDeviceId)?.toDomain()
}
