package com.cephcoding.easydrop.core.transfer.model

enum class TransferDirection { SEND, RECEIVE }

data class TransferMetadata(
    val fileName: String,
    val sizeBytes: Long,
    val mimeType: String,
    val chunkSizeBytes: Int,
    val totalChunks: Int,
    val expectedSha256: String
)

data class Transfer(
    val transferId: String,
    val peerDeviceId: String,
    val peerDeviceName: String,
    val direction: TransferDirection,
    val metadata: TransferMetadata,
    val state: TransferState,
    val committedBytes: Long,
    val sourceUri: String?,
    val stagingPath: String?,
    val destinationUri: String?,
    val failureReason: String?,
    val createdAt: Long,
    val updatedAt: Long
)

/** In-memory-only overlay — never persisted, never derived from Room writes (those are too coarse-grained for smooth UI). */
data class TransferProgress(
    val transferId: String,
    val committedBytes: Long,
    val totalBytes: Long,
    val bytesPerSecond: Double,
    val etaSeconds: Long?
) {
    val percentComplete: Float
        get() = if (totalBytes <= 0L) 0f else (committedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
}

data class IncomingTransferRequest(
    val transferId: String,
    val peerDeviceName: String,
    val metadata: TransferMetadata
)
