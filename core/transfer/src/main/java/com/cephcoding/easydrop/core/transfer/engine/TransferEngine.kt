package com.cephcoding.easydrop.core.transfer.engine

import com.cephcoding.easydrop.core.network.model.ConnectionTarget
import com.cephcoding.easydrop.core.network.model.EASYDROP_PROTOCOL_VERSION
import com.cephcoding.easydrop.core.transfer.client.TransferCreateOutcome
import com.cephcoding.easydrop.core.transfer.client.TransferHttpClient
import com.cephcoding.easydrop.core.transfer.client.TransferProgressOutcome
import com.cephcoding.easydrop.core.transfer.data.TransferReconciler
import com.cephcoding.easydrop.core.transfer.data.TransferRepository
import com.cephcoding.easydrop.core.transfer.io.TransferSourceReader
import com.cephcoding.easydrop.core.transfer.model.IncomingTransferRequest
import com.cephcoding.easydrop.core.transfer.model.Transfer
import com.cephcoding.easydrop.core.transfer.model.TransferDirection
import com.cephcoding.easydrop.core.transfer.model.TransferMetadata
import com.cephcoding.easydrop.core.transfer.model.TransferState
import com.cephcoding.easydrop.core.transfer.model.TransferTuning
import com.cephcoding.easydrop.core.transfer.server.TransferCreateRequest
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

/**
 * The Android-independent transfer coordinator — no Service/Context/Compose imports anywhere in
 * this class. [com.cephcoding.easydrop.core.transfer] foreground service (in `:app`) is a thin
 * lifecycle shell around this; this class's own lifetime is the Koin singleton's, not tied to it.
 *
 * Only drives the SEND side's active work (creating, polling for acceptance, pushing chunks,
 * resuming). The RECEIVE side has nothing for a client loop to drive — chunks arrive as pushes
 * into [com.cephcoding.easydrop.core.transfer.server.TransferRoutes], which already does its own
 * verification inline; this class's job for RECEIVE transfers is state transitions only
 * (accept/reject/pause/resume/cancel) plus surfacing [incomingRequest].
 */
class TransferEngine(
    private val repository: TransferRepository,
    private val reconciler: TransferReconciler,
    private val peerSessionRegistry: PeerSessionRegistry,
    private val httpClient: TransferHttpClient,
    private val chunkSender: ChunkSender,
    private val sourceReader: TransferSourceReader,
    private val tuning: TransferTuning = TransferTuning(),
    externalScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
) {
    // Without a handler, an uncaught exception in a launched job vanishes into the thread's
    // default handler and the affected transfer is left stuck forever with no diagnostic trail —
    // runSend also has its own try/catch below so this is a last-resort net, not the primary guard.
    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        throwable.printStackTrace()
    }
    private val engineScope = CoroutineScope(externalScope.coroutineContext + SupervisorJob() + exceptionHandler)
    private val semaphore = Semaphore(tuning.maxConcurrentTransfers)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val initMutex = Mutex()
    private var initialized = false

    val transfers: Flow<List<Transfer>> = repository.observeAll()

    val incomingRequest: Flow<IncomingTransferRequest?> = repository.observeActive().map { list ->
        list.firstOrNull { it.direction == TransferDirection.RECEIVE && it.state == TransferState.AWAITING_ACCEPTANCE }
            ?.let { IncomingTransferRequest(it.transferId, it.peerDeviceName, it.metadata) }
    }

    suspend fun initialize() {
        initMutex.withLock {
            if (initialized) return
            reconciler.reconcile()
            initialized = true
        }
        drain()
    }

    suspend fun enqueueSend(
        sessionId: String,
        sourceUri: String,
        fileName: String,
        sizeBytes: Long,
        mimeType: String
    ): Transfer? {
        val peer = peerSessionRegistry.find(sessionId) ?: return null
        val chunkSizeBytes = tuning.chunkSizeBytes
        val totalChunks = chunkCount(sizeBytes, chunkSizeBytes)
        val expectedSha256 = sourceReader.sha256(sourceUri)
        sourceReader.takePersistableReadPermission(sourceUri)
        val now = System.currentTimeMillis()

        val transfer = Transfer(
            transferId = UUID.randomUUID().toString(),
            peerDeviceId = peer.peerDeviceId,
            peerDeviceName = peer.peerDeviceName,
            direction = TransferDirection.SEND,
            metadata = TransferMetadata(fileName, sizeBytes, mimeType, chunkSizeBytes, totalChunks, expectedSha256),
            state = TransferState.QUEUED,
            committedBytes = 0L,
            sourceUri = sourceUri,
            stagingPath = null,
            destinationUri = null,
            failureReason = null,
            createdAt = now,
            updatedAt = now
        )
        repository.insert(transfer)
        drain()
        return transfer
    }

    fun respondToIncoming(transferId: String, accepted: Boolean) {
        engineScope.launch {
            if (accepted) {
                repository.transitionState(transferId, TransferState.TRANSFERRING)
            } else {
                repository.transitionState(transferId, TransferState.FAILED, "rejected_by_receiver")
            }
        }
    }

    fun pause(transferId: String) {
        activeJobs[transferId]?.cancel()
        engineScope.launch {
            repository.transitionState(transferId, TransferState.PAUSED)
        }
    }

    fun resume(transferId: String) {
        engineScope.launch {
            val transfer = repository.find(transferId) ?: return@launch
            val resumedState = when (transfer.state) {
                TransferState.PAUSED -> TransferState.TRANSFERRING
                TransferState.INTERRUPTED -> TransferState.RETRYING
                else -> return@launch
            }
            if (!repository.transitionState(transferId, resumedState)) return@launch

            if (transfer.direction == TransferDirection.RECEIVE) {
                // Nothing active to drive — the receiver is just ready to accept chunks again,
                // RETRYING is a momentary stop on the way back to TRANSFERRING.
                if (resumedState == TransferState.RETRYING) {
                    repository.transitionState(transferId, TransferState.TRANSFERRING)
                }
                return@launch
            }
            launchSendJob(transferId)
        }
    }

    fun cancel(transferId: String) {
        activeJobs[transferId]?.cancel()
        engineScope.launch {
            val transfer = repository.find(transferId) ?: return@launch
            if (transfer.direction == TransferDirection.SEND) {
                val peer = peerSessionRegistry.findLatestForDevice(transfer.peerDeviceId)
                if (peer != null) {
                    httpClient.cancel(ConnectionTarget(peer.host, peer.port), peer.token, transferId)
                }
            }
            repository.transitionState(transferId, TransferState.CANCELLED)
            transfer.stagingPath?.let { File(it).delete() }
        }
    }

    private suspend fun drain() {
        val queued = repository.observeActive().first().filter {
            it.direction == TransferDirection.SEND && it.state == TransferState.QUEUED
        }
        for (transfer in queued) {
            launchSendJob(transfer.transferId)
        }
    }

    private fun launchSendJob(transferId: String) {
        if (activeJobs.containsKey(transferId)) return
        val job = engineScope.launch {
            semaphore.withPermit {
                try {
                    runSend(transferId)
                } catch (e: CancellationException) {
                    throw e // pause()/cancel() cancel this job deliberately — must propagate, not be treated as a failure
                } catch (e: Exception) {
                    e.printStackTrace()
                    repository.transitionState(transferId, TransferState.INTERRUPTED)
                }
            }
        }
        activeJobs[transferId] = job
        job.invokeOnCompletion { activeJobs.remove(transferId) }
    }

    private suspend fun runSend(transferId: String) {
        val transfer = repository.find(transferId) ?: return
        val peer = peerSessionRegistry.findLatestForDevice(transfer.peerDeviceId)
        if (peer == null) {
            repository.transitionState(transferId, TransferState.FAILED, "peer_session_unavailable")
            return
        }
        val target = ConnectionTarget(peer.host, peer.port)

        if (!repository.transitionState(transferId, TransferState.CONNECTING)) return

        val createOutcome = httpClient.create(
            target,
            peer.token,
            TransferCreateRequest(
                transferId = transfer.transferId,
                fileName = transfer.metadata.fileName,
                sizeBytes = transfer.metadata.sizeBytes,
                mimeType = transfer.metadata.mimeType,
                chunkSizeBytes = transfer.metadata.chunkSizeBytes,
                totalChunks = transfer.metadata.totalChunks,
                expectedSha256 = transfer.metadata.expectedSha256,
                protocolVersion = EASYDROP_PROTOCOL_VERSION
            )
        )
        when (createOutcome) {
            is TransferCreateOutcome.Success -> {
                val remoteState = runCatching { TransferState.valueOf(createOutcome.response.state) }.getOrNull()
                if (remoteState != null) repository.transitionState(transferId, remoteState)
            }
            is TransferCreateOutcome.Rejected, is TransferCreateOutcome.Failure -> {
                repository.transitionState(transferId, TransferState.INTERRUPTED)
                return
            }
        }

        if (!awaitAcceptance(transferId, target, peer.token)) return

        sendChunks(transferId, target, peer.token)
    }

    private suspend fun awaitAcceptance(transferId: String, target: ConnectionTarget, token: String): Boolean {
        val deadline = System.currentTimeMillis() + tuning.acceptancePollTimeoutMillis
        while (System.currentTimeMillis() < deadline) {
            val current = repository.find(transferId) ?: return false
            if (current.state == TransferState.TRANSFERRING) return true
            if (current.state != TransferState.AWAITING_ACCEPTANCE) return false

            when (val outcome = httpClient.progress(target, token, transferId)) {
                is TransferProgressOutcome.Success -> {
                    when (runCatching { TransferState.valueOf(outcome.response.state) }.getOrNull()) {
                        TransferState.TRANSFERRING -> {
                            repository.transitionState(transferId, TransferState.TRANSFERRING)
                            return true
                        }
                        TransferState.FAILED, TransferState.CANCELLED -> {
                            val remoteState = TransferState.valueOf(outcome.response.state)
                            repository.transitionState(transferId, remoteState, outcome.response.failureReason)
                            return false
                        }
                        else -> Unit // still AWAITING_ACCEPTANCE — keep polling
                    }
                }
                is TransferProgressOutcome.Failure -> Unit // transient network failure — keep polling until timeout
            }
            delay(tuning.acceptancePollIntervalMillis)
        }
        repository.transitionState(transferId, TransferState.INTERRUPTED)
        return false
    }

    private suspend fun sendChunks(transferId: String, target: ConnectionTarget, token: String) {
        val transfer = repository.find(transferId) ?: return
        val sourceUri = transfer.sourceUri ?: return

        // Receiver is the sole authority on committed progress — always re-query before writing
        // another byte, even on what looks like a first send, never trust local state.
        val startIndex = when (val outcome = httpClient.progress(target, token, transferId)) {
            is TransferProgressOutcome.Success -> outcome.response.nextExpectedIndex
            is TransferProgressOutcome.Failure -> {
                repository.transitionState(transferId, TransferState.INTERRUPTED)
                return
            }
        }

        for (index in startIndex until transfer.metadata.totalChunks) {
            val offset = index.toLong() * transfer.metadata.chunkSizeBytes
            val isFinal = index == transfer.metadata.totalChunks - 1
            val length = if (isFinal) transfer.metadata.sizeBytes - offset else transfer.metadata.chunkSizeBytes.toLong()

            val result = sourceReader.openStream(sourceUri, skipBytes = offset).use { stream ->
                chunkSender.sendChunk(httpClient.chunkUrl(target, transferId, index), token, offset, length, stream)
            }

            when (result) {
                is ChunkSendResult.Acknowledged -> {
                    val committed = repository.commitChunk(transferId, offset + length, index + 1)
                    if (!committed) {
                        // Local state moved out from under us (e.g. paused/cancelled concurrently)
                        // — stop sending rather than keep pushing chunks nothing will record.
                        return
                    }
                }
                is ChunkSendResult.Rejected, is ChunkSendResult.TransportFailure -> {
                    repository.transitionState(transferId, TransferState.INTERRUPTED)
                    return
                }
            }
        }

        finalizeSend(transferId, target, token)
    }

    private suspend fun finalizeSend(transferId: String, target: ConnectionTarget, token: String) {
        // All bytes sent — the receiver already ran its own verification inline on the final
        // chunk's ack (see TransferVerifier); find out what it concluded rather than assuming
        // success just because every chunk individually got a 200.
        when (val outcome = httpClient.progress(target, token, transferId)) {
            is TransferProgressOutcome.Success -> {
                if (!repository.transitionState(transferId, TransferState.VERIFYING)) return
                when (runCatching { TransferState.valueOf(outcome.response.state) }.getOrNull()) {
                    TransferState.COMPLETED -> repository.transitionState(transferId, TransferState.COMPLETED)
                    else -> repository.transitionState(
                        transferId,
                        TransferState.FAILED,
                        outcome.response.failureReason ?: "verification_state_unknown"
                    )
                }
            }
            is TransferProgressOutcome.Failure -> repository.transitionState(transferId, TransferState.INTERRUPTED)
        }
    }

    private fun chunkCount(sizeBytes: Long, chunkSizeBytes: Int): Int =
        ((sizeBytes + chunkSizeBytes - 1) / chunkSizeBytes).toInt()
}
