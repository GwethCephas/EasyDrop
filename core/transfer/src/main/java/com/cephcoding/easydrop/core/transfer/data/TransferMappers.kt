package com.cephcoding.easydrop.core.transfer.data

import com.cephcoding.easydrop.core.transfer.model.PeerBinding
import com.cephcoding.easydrop.core.transfer.model.PeerSession
import com.cephcoding.easydrop.core.transfer.model.Transfer
import com.cephcoding.easydrop.core.transfer.model.TransferDirection
import com.cephcoding.easydrop.core.transfer.model.TransferMetadata
import com.cephcoding.easydrop.core.transfer.model.TransferState

fun TransferEntity.toDomain(): Transfer = Transfer(
    transferId = transferId,
    peerDeviceId = peerDeviceId,
    peerDeviceName = peerDeviceName,
    direction = TransferDirection.valueOf(direction),
    metadata = TransferMetadata(
        fileName = fileName,
        sizeBytes = sizeBytes,
        mimeType = mimeType,
        chunkSizeBytes = chunkSizeBytes,
        totalChunks = totalChunks,
        expectedSha256 = expectedSha256
    ),
    state = TransferState.valueOf(state),
    committedBytes = committedBytes,
    sourceUri = sourceUri,
    stagingPath = stagingPath,
    destinationUri = destinationUri,
    failureReason = failureReason,
    createdAt = createdAt,
    updatedAt = updatedAt
)

fun Transfer.toEntity(): TransferEntity = TransferEntity(
    transferId = transferId,
    peerDeviceId = peerDeviceId,
    peerDeviceName = peerDeviceName,
    direction = direction.name,
    fileName = metadata.fileName,
    sizeBytes = metadata.sizeBytes,
    mimeType = metadata.mimeType,
    chunkSizeBytes = metadata.chunkSizeBytes,
    totalChunks = metadata.totalChunks,
    expectedSha256 = metadata.expectedSha256,
    state = state.name,
    committedBytes = committedBytes,
    committedChunkCount = if (metadata.chunkSizeBytes > 0) (committedBytes / metadata.chunkSizeBytes).toInt() else 0,
    sourceUri = sourceUri,
    stagingPath = stagingPath,
    destinationUri = destinationUri,
    failureReason = failureReason,
    createdAt = createdAt,
    updatedAt = updatedAt
)

fun PeerBindingEntity.toDomain(): PeerBinding = PeerBinding(
    peerDeviceId = peerDeviceId,
    peerDeviceName = peerDeviceName,
    sessionId = sessionId,
    tokenHash = tokenHash,
    establishedAt = establishedAt
)

fun PeerBinding.toEntity(): PeerBindingEntity = PeerBindingEntity(
    peerDeviceId = peerDeviceId,
    peerDeviceName = peerDeviceName,
    sessionId = sessionId,
    tokenHash = tokenHash,
    establishedAt = establishedAt
)

fun PeerSessionEntity.toDomain(): PeerSession = PeerSession(
    sessionId = sessionId,
    peerDeviceId = peerDeviceId,
    peerDeviceName = peerDeviceName,
    host = host,
    port = port,
    token = token,
    establishedAt = establishedAt
)

fun PeerSession.toEntity(): PeerSessionEntity = PeerSessionEntity(
    sessionId = sessionId,
    peerDeviceId = peerDeviceId,
    peerDeviceName = peerDeviceName,
    host = host,
    port = port,
    token = token,
    establishedAt = establishedAt
)
