package com.cephcoding.easydrop.core.transfer.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "transfers")
data class TransferEntity(
    @PrimaryKey val transferId: String,
    val peerDeviceId: String,
    val peerDeviceName: String,
    val direction: String,
    val fileName: String,
    val sizeBytes: Long,
    val mimeType: String,
    val chunkSizeBytes: Int,
    val totalChunks: Int,
    val expectedSha256: String,
    val state: String,
    val committedBytes: Long,
    val committedChunkCount: Int,
    val sourceUri: String?,
    val stagingPath: String?,
    val destinationUri: String?,
    val failureReason: String?,
    val createdAt: Long,
    val updatedAt: Long
)

/** Receiver-side: backs [com.cephcoding.easydrop.core.transfer.server.TransferAuthenticator]'s post-restart auth fallback. Hash only, never the raw token. */
@Entity(tableName = "peer_bindings")
data class PeerBindingEntity(
    @PrimaryKey val peerDeviceId: String,
    val peerDeviceName: String,
    val sessionId: String,
    val tokenHash: String,
    val establishedAt: Long
)

/**
 * Sender-side: the durable backing for [com.cephcoding.easydrop.core.transfer.engine.PeerSessionRegistry].
 * Unlike [PeerBindingEntity] this stores the raw token, deliberately — it's the credential *this*
 * device presents on future requests to the peer, not something being verified against an
 * incoming claim, so there's nothing to hash against. Without this, a sender whose process dies
 * mid-transfer could never resume or cancel after restart (nothing to reach the peer with).
 */
@Entity(tableName = "peer_sessions")
data class PeerSessionEntity(
    @PrimaryKey val sessionId: String,
    val peerDeviceId: String,
    val peerDeviceName: String,
    val host: String,
    val port: Int,
    val token: String,
    val establishedAt: Long
)
