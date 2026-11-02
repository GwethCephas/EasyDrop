package com.cephcoding.easydrop.core.transfer.server

import com.cephcoding.easydrop.core.transfer.data.TransferRepository
import com.cephcoding.easydrop.core.transfer.engine.ChunkReceiver
import com.cephcoding.easydrop.core.transfer.engine.ChunkWriteResult
import com.cephcoding.easydrop.core.transfer.engine.TransferVerifier
import com.cephcoding.easydrop.core.transfer.io.TransferStaging
import com.cephcoding.easydrop.core.transfer.model.Transfer
import com.cephcoding.easydrop.core.transfer.model.TransferDirection
import com.cephcoding.easydrop.core.transfer.model.TransferMetadata
import com.cephcoding.easydrop.core.transfer.model.TransferState
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.request.header
import io.ktor.server.request.receive
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import io.ktor.server.routing.routing

private val SHA256_HEX = Regex("^[0-9a-fA-F]{64}$")
private val InsufficientStorage = HttpStatusCode(507, "Insufficient Storage")

fun Application.transferRoutes(
    authenticator: TransferAuthenticator,
    repository: TransferRepository,
    staging: TransferStaging,
    chunkReceiver: ChunkReceiver,
    verifier: TransferVerifier,
    protocolVersion: Int
) {
    routing {
        route("/transfer") {
            post("/create") { handleCreate(call, authenticator, repository, staging, protocolVersion) }
            route("/{id}") {
                put("/chunk/{index}") { handleChunk(call, authenticator, repository, chunkReceiver, verifier) }
                get("/progress") { handleProgress(call, authenticator, repository) }
                post("/cancel") { handleCancel(call, authenticator, repository) }
            }
        }
    }
}

private suspend fun authenticatedPeer(call: ApplicationCall, authenticator: TransferAuthenticator): AuthenticatedPeer? {
    val token = call.request.header(TransferHeaders.TOKEN)
    val peer = authenticator.authenticate(token)
    if (peer == null) {
        call.respond(HttpStatusCode.Unauthorized, TransferErrorResponse("unauthorized"))
    }
    return peer
}

private fun sanitizeFileName(raw: String): String? {
    val stripped = raw.replace("/", "").replace("\\", "").replace("..", "").trim()
    return stripped.ifEmpty { null }
}

private suspend fun handleCreate(
    call: ApplicationCall,
    authenticator: TransferAuthenticator,
    repository: TransferRepository,
    staging: TransferStaging,
    protocolVersion: Int
) {
    val peer = authenticatedPeer(call, authenticator) ?: return
    val request = call.receive<TransferCreateRequest>()

    if (request.protocolVersion != protocolVersion) {
        call.respond(HttpStatusCode.BadRequest, TransferErrorResponse("protocol_version_mismatch"))
        return
    }
    if (request.sizeBytes <= 0L || request.chunkSizeBytes <= 0) {
        call.respond(HttpStatusCode.BadRequest, TransferErrorResponse("invalid_size"))
        return
    }
    val expectedTotalChunks = ((request.sizeBytes + request.chunkSizeBytes - 1) / request.chunkSizeBytes).toInt()
    if (request.totalChunks != expectedTotalChunks) {
        call.respond(HttpStatusCode.BadRequest, TransferErrorResponse("invalid_chunk_count"))
        return
    }
    val fileName = sanitizeFileName(request.fileName)
    if (fileName == null) {
        call.respond(HttpStatusCode.BadRequest, TransferErrorResponse("invalid_file_name"))
        return
    }
    if (!SHA256_HEX.matches(request.expectedSha256)) {
        call.respond(HttpStatusCode.BadRequest, TransferErrorResponse("invalid_checksum_format"))
        return
    }

    val existing = repository.find(request.transferId)
    if (existing != null) {
        val matches = existing.metadata == TransferMetadata(
            fileName = fileName,
            sizeBytes = request.sizeBytes,
            mimeType = request.mimeType,
            chunkSizeBytes = request.chunkSizeBytes,
            totalChunks = request.totalChunks,
            expectedSha256 = request.expectedSha256
        )
        if (matches) {
            call.respond(TransferCreateResponse(existing.transferId, existing.state.name))
        } else {
            call.respond(HttpStatusCode.Conflict, TransferErrorResponse("transfer_id_in_use"))
        }
        return
    }

    if (staging.availableBytes() < request.sizeBytes) {
        call.respond(InsufficientStorage, TransferErrorResponse("insufficient_storage"))
        return
    }

    val stagingFile = staging.stagingFile(request.transferId)
    val now = System.currentTimeMillis()
    val transfer = Transfer(
        transferId = request.transferId,
        peerDeviceId = peer.deviceId,
        peerDeviceName = peer.deviceName,
        direction = TransferDirection.RECEIVE,
        metadata = TransferMetadata(
            fileName = fileName,
            sizeBytes = request.sizeBytes,
            mimeType = request.mimeType,
            chunkSizeBytes = request.chunkSizeBytes,
            totalChunks = request.totalChunks,
            expectedSha256 = request.expectedSha256
        ),
        state = TransferState.AWAITING_ACCEPTANCE,
        committedBytes = 0L,
        sourceUri = null,
        stagingPath = stagingFile.path,
        destinationUri = null,
        failureReason = null,
        createdAt = now,
        updatedAt = now
    )
    repository.insert(transfer)
    call.respond(TransferCreateResponse(transfer.transferId, transfer.state.name))
}

private suspend fun handleChunk(
    call: ApplicationCall,
    authenticator: TransferAuthenticator,
    repository: TransferRepository,
    chunkReceiver: ChunkReceiver,
    verifier: TransferVerifier
) {
    val peer = authenticatedPeer(call, authenticator) ?: return
    val transferId = call.parameters["id"]!!
    val index = call.parameters["index"]?.toIntOrNull()
    val offsetHeader = call.request.header(TransferHeaders.OFFSET)?.toLongOrNull()
    val contentLength = call.request.header("Content-Length")?.toLongOrNull()

    val transfer = repository.find(transferId)
    if (transfer == null || transfer.peerDeviceId != peer.deviceId) {
        call.respond(HttpStatusCode.NotFound, TransferErrorResponse("not_found"))
        return
    }
    if (transfer.state != TransferState.TRANSFERRING) {
        call.respond(HttpStatusCode.Conflict, TransferErrorResponse("not_transferring"))
        return
    }
    if (index == null || index < 0 || index >= transfer.metadata.totalChunks) {
        call.respond(HttpStatusCode.BadRequest, TransferErrorResponse("invalid_chunk_index"))
        return
    }

    val chunkSize = transfer.metadata.chunkSizeBytes
    val expectedOffset = index.toLong() * chunkSize
    val isFinalChunk = index == transfer.metadata.totalChunks - 1
    val expectedLength = if (isFinalChunk) transfer.metadata.sizeBytes - expectedOffset else chunkSize.toLong()

    if (offsetHeader != expectedOffset) {
        call.respond(HttpStatusCode.BadRequest, TransferErrorResponse("invalid_offset"))
        return
    }
    if (contentLength != expectedLength) {
        call.respond(HttpStatusCode.BadRequest, TransferErrorResponse("invalid_length"))
        return
    }
    if (expectedOffset + expectedLength > transfer.metadata.sizeBytes) {
        call.respond(HttpStatusCode.BadRequest, TransferErrorResponse("exceeds_file_bounds"))
        return
    }

    // Idempotent re-ack: this index's bytes are already durably committed, don't rewrite.
    if (expectedOffset + expectedLength <= transfer.committedBytes) {
        call.respond(ChunkAckResponse(index, transfer.committedBytes))
        return
    }
    if (expectedOffset > transfer.committedBytes) {
        // Out-of-order: the sender is ahead of what's been committed — reject, it must resume
        // from /progress instead of guessing.
        call.respond(HttpStatusCode.Conflict, TransferErrorResponse("out_of_order_chunk"))
        return
    }

    val stagingPath = transfer.stagingPath
    if (stagingPath == null) {
        call.respond(HttpStatusCode.InternalServerError, TransferErrorResponse("missing_staging_path"))
        return
    }

    val result = chunkReceiver.writeChunk(stagingPath, expectedOffset, expectedLength, call.receiveChannel())
    when (result) {
        is ChunkWriteResult.ChannelClosedEarly -> {
            call.respond(HttpStatusCode.BadRequest, TransferErrorResponse("incomplete_body"))
        }
        is ChunkWriteResult.Written -> {
            val newCommittedBytes = expectedOffset + expectedLength
            val newChunkCount = index + 1
            val committed = repository.commitChunk(transferId, newCommittedBytes, newChunkCount)
            if (!committed) {
                call.respond(HttpStatusCode.Conflict, TransferErrorResponse("not_transferring"))
                return
            }
            if (newCommittedBytes == transfer.metadata.sizeBytes) {
                // Last chunk — verify inline, synchronously, before acknowledging it. This is what
                // makes "never show a completed transfer before verification finishes" true by
                // construction rather than a race the sender has to avoid on its own.
                verifier.verifyAndFinalize(transferId)
            }
            // The sender computed its own digest while streaming (it can't know a chunk's hash
            // before it finishes sending it, so there's no point requiring one in the request) —
            // handing back what the receiver actually wrote lets the sender verify post hoc and
            // retry that specific chunk on mismatch, without a double-read on either side.
            call.respond(ChunkAckResponse(index, newCommittedBytes, chunkSha256 = result.digestHex))
        }
    }
}

private suspend fun handleProgress(call: ApplicationCall, authenticator: TransferAuthenticator, repository: TransferRepository) {
    val peer = authenticatedPeer(call, authenticator) ?: return
    val transferId = call.parameters["id"]!!
    val transfer = repository.find(transferId)
    if (transfer == null || transfer.peerDeviceId != peer.deviceId) {
        call.respond(HttpStatusCode.NotFound, TransferErrorResponse("not_found"))
        return
    }
    val nextExpectedIndex = if (transfer.metadata.chunkSizeBytes > 0) {
        (transfer.committedBytes / transfer.metadata.chunkSizeBytes).toInt()
    } else {
        0
    }
    call.respond(
        TransferProgressResponse(
            state = transfer.state.name,
            committedBytes = transfer.committedBytes,
            nextExpectedIndex = nextExpectedIndex,
            failureReason = transfer.failureReason
        )
    )
}

private suspend fun handleCancel(call: ApplicationCall, authenticator: TransferAuthenticator, repository: TransferRepository) {
    val peer = authenticatedPeer(call, authenticator) ?: return
    val transferId = call.parameters["id"]!!
    val transfer = repository.find(transferId)
    if (transfer == null || transfer.peerDeviceId != peer.deviceId) {
        call.respond(HttpStatusCode.NotFound, TransferErrorResponse("not_found"))
        return
    }
    val cancelled = repository.transitionState(transferId, TransferState.CANCELLED)
    if (!cancelled) {
        call.respond(HttpStatusCode.Conflict, TransferErrorResponse("already_terminal"))
        return
    }
    transfer.stagingPath?.let { java.io.File(it).delete() }
    call.respond(TransferCancelResponse(TransferState.CANCELLED.name))
}
