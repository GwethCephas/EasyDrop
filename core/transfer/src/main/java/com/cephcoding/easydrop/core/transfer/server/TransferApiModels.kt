package com.cephcoding.easydrop.core.transfer.server

import kotlinx.serialization.Serializable

@Serializable
data class TransferCreateRequest(
    val transferId: String,
    val fileName: String,
    val sizeBytes: Long,
    val mimeType: String,
    val chunkSizeBytes: Int,
    val totalChunks: Int,
    val expectedSha256: String,
    val protocolVersion: Int
)

@Serializable
data class TransferCreateResponse(val transferId: String, val state: String)

@Serializable
data class ChunkAckResponse(val index: Int, val committedBytes: Long, val chunkSha256: String? = null)

@Serializable
data class TransferProgressResponse(
    val state: String,
    val committedBytes: Long,
    val nextExpectedIndex: Int,
    val failureReason: String? = null
)

@Serializable
data class TransferCancelResponse(val state: String)

@Serializable
data class TransferErrorResponse(val reason: String)
