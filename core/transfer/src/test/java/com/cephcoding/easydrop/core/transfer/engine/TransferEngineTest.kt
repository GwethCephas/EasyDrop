package com.cephcoding.easydrop.core.transfer.engine

import com.cephcoding.easydrop.core.network.crypto.PairingCrypto
import com.cephcoding.easydrop.core.network.model.ConnectionTarget
import com.cephcoding.easydrop.core.network.model.PairedSession
import com.cephcoding.easydrop.core.network.pairing.InitiateOutcome
import com.cephcoding.easydrop.core.network.pairing.PairingSessionStore
import com.cephcoding.easydrop.core.network.pairing.VerifyOutcome
import com.cephcoding.easydrop.core.transfer.client.TransferHttpClient
import com.cephcoding.easydrop.core.transfer.crypto.TransferHashing
import com.cephcoding.easydrop.core.transfer.data.FakeTransferRepository
import com.cephcoding.easydrop.core.transfer.data.TransferReconciler
import com.cephcoding.easydrop.core.transfer.io.SourceFileMetadata
import com.cephcoding.easydrop.core.transfer.io.TransferSourceReader
import com.cephcoding.easydrop.core.transfer.io.TransferStaging
import com.cephcoding.easydrop.core.transfer.model.PeerSession
import com.cephcoding.easydrop.core.transfer.model.TransferDirection
import com.cephcoding.easydrop.core.transfer.model.TransferState
import com.cephcoding.easydrop.core.transfer.model.TransferTuning
import com.cephcoding.easydrop.core.transfer.server.TransferAuthenticator
import com.cephcoding.easydrop.core.transfer.server.transferRoutes
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO as ClientCIO
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation as ClientContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.cio.CIO as ServerCIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation as ServerContentNegotiation
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.util.Base64
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

/**
 * Uses a real loopback [embeddedServer] (same mechanism [com.cephcoding.easydrop.core.network.server.EasyDropServer]
 * uses in production) rather than Ktor's `testApplication`, which rejects absolute host:port URLs
 * — exactly what [TransferHttpClient]/[ChunkSender] legitimately build. A real socket on 127.0.0.1
 * is both more faithful to production and sidesteps that limitation entirely.
 */
class TransferEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val servers = mutableListOf<EmbeddedServer<*, *>>()

    @After
    fun tearDown() {
        servers.forEach { it.stop(gracePeriodMillis = 0, timeoutMillis = 200) }
    }

    private class FakeStaging(private val dir: File) : TransferStaging {
        override fun stagingFile(transferId: String): File = File(dir, "$transferId.part")
        override fun availableBytes(): Long = Long.MAX_VALUE
    }

    private class FakeSourceReader(private val content: ByteArray) : TransferSourceReader {
        override fun openStream(sourceUri: String, skipBytes: Long): InputStream {
            val stream = ByteArrayInputStream(content)
            var remaining = skipBytes
            while (remaining > 0) {
                val skipped = stream.skip(remaining)
                if (skipped <= 0) break
                remaining -= skipped
            }
            return stream
        }
        override fun metadata(sourceUri: String) = SourceFileMetadata("file.bin", content.size.toLong(), "application/octet-stream")
        override fun sha256(sourceUri: String): String = TransferHashing.sha256Hex(content)
        override fun takePersistableReadPermission(sourceUri: String) = Unit
        override fun isReadable(sourceUri: String): Boolean = true
    }

    private suspend fun startReceiver(sessionStore: PairingSessionStore, repository: FakeTransferRepository): Int {
        val instance = embeddedServer(ServerCIO, port = 0, host = "127.0.0.1") {
            install(ServerContentNegotiation) { json() }
            val authenticator = TransferAuthenticator(sessionStore, repository)
            val verifier = TransferVerifier(repository)
            transferRoutes(authenticator, repository, FakeStaging(tempFolder.root), ChunkReceiver(), verifier, protocolVersion = 1)
        }
        instance.start(wait = false)
        servers += instance
        return instance.engine.resolvedConnectors().first().port
    }

    private suspend fun pairedToken(sessionStore: PairingSessionStore, peerDeviceId: String): String {
        val clientNonce = PairingCrypto.generateNonce()
        val initiated = sessionStore.initiate("127.0.0.1", clientNonce, peerDeviceId, "Peer Device")
        check(initiated is InitiateOutcome.Created)
        val pin = sessionStore.currentPin.value!!
        val derivedKey = PairingCrypto.deriveKey(pin, initiated.salt, initiated.iterations)
        val proof = PairingCrypto.clientProof(derivedKey, clientNonce, initiated.serverNonce, initiated.sessionId)
        val outcome = sessionStore.verify("127.0.0.1", initiated.sessionId, proof)
        check(outcome is VerifyOutcome.Success)
        return encode(outcome.sessionToken)
    }

    private suspend fun seedPeerSession(peerSessionRegistry: PeerSessionRegistry, port: Int, token: String) {
        peerSessionRegistry.register(
            ConnectionTarget("127.0.0.1", port, "Receiver", "receiver-device"),
            PairedSession("session-1", token, "receiver-device", "Receiver", 0L)
        )
    }

    /** Simulates the user tapping Accept shortly after an incoming request appears. */
    private fun kotlinx.coroutines.CoroutineScope.autoAccept(receiverRepository: FakeTransferRepository) = launch {
        while (true) {
            val incoming = receiverRepository.observeActive().first()
                .firstOrNull { it.direction == TransferDirection.RECEIVE && it.state == TransferState.AWAITING_ACCEPTANCE }
            if (incoming != null) {
                receiverRepository.transitionState(incoming.transferId, TransferState.TRANSFERRING)
                return@launch
            }
            delay(10)
        }
    }

    private suspend fun awaitSenderTerminal(senderRepository: FakeTransferRepository, transferId: String, timeoutMs: Long = 5_000): TransferState =
        withTimeout(timeoutMs) {
            senderRepository.observeAll().first { list ->
                list.any { it.transferId == transferId && it.state in setOf(TransferState.COMPLETED, TransferState.FAILED, TransferState.CANCELLED) }
            }.first { it.transferId == transferId }.state
        }

    @Test
    fun `a cooperative transfer completes end to end with matching content`() = runBlocking {
        val sessionStore = PairingSessionStore(iterations = 10)
        val receiverRepository = FakeTransferRepository()
        val port = startReceiver(sessionStore, receiverRepository)
        val httpClient = HttpClient(ClientCIO) { install(ClientContentNegotiation) { json() } }
        val token = pairedToken(sessionStore, peerDeviceId = "sender-device")

        val senderRepository = FakeTransferRepository()
        val peerSessionRegistry = PeerSessionRegistry(senderRepository)
        seedPeerSession(peerSessionRegistry, port, token)

        val content = Random(seed = 9).nextBytes(10_000)
        val engine = TransferEngine(
            repository = senderRepository,
            reconciler = TransferReconciler(senderRepository),
            peerSessionRegistry = peerSessionRegistry,
            httpClient = TransferHttpClient(httpClient),
            chunkSender = ChunkSender(httpClient),
            sourceReader = FakeSourceReader(content),
            tuning = TransferTuning(chunkSizeBytes = 4_000, acceptancePollIntervalMillis = 20, acceptancePollTimeoutMillis = 3_000),
            externalScope = this
        )

        val acceptJob = autoAccept(receiverRepository)
        val transfer = engine.enqueueSend("session-1", "fake://source", "file.bin", content.size.toLong(), "application/octet-stream")
        assertTrue(transfer != null)

        val finalState = awaitSenderTerminal(senderRepository, transfer!!.transferId)
        acceptJob.cancel()

        assertEquals(TransferState.COMPLETED, finalState)
        assertEquals(TransferState.COMPLETED, receiverRepository.find(transfer.transferId)!!.state)
        assertEquals(content.toList(), File(tempFolder.root, "${transfer.transferId}.part").readBytes().toList())
    }

    @Test
    fun `a rejected transfer ends failed on the sender with the rejection reason`() = runBlocking {
        val sessionStore = PairingSessionStore(iterations = 10)
        val receiverRepository = FakeTransferRepository()
        val port = startReceiver(sessionStore, receiverRepository)
        val httpClient = HttpClient(ClientCIO) { install(ClientContentNegotiation) { json() } }
        val token = pairedToken(sessionStore, peerDeviceId = "sender-device")

        val senderRepository = FakeTransferRepository()
        val peerSessionRegistry = PeerSessionRegistry(senderRepository)
        seedPeerSession(peerSessionRegistry, port, token)

        val content = byteArrayOf(1, 2, 3, 4)
        val engine = TransferEngine(
            repository = senderRepository,
            reconciler = TransferReconciler(senderRepository),
            peerSessionRegistry = peerSessionRegistry,
            httpClient = TransferHttpClient(httpClient),
            chunkSender = ChunkSender(httpClient),
            sourceReader = FakeSourceReader(content),
            tuning = TransferTuning(chunkSizeBytes = 4_000, acceptancePollIntervalMillis = 20, acceptancePollTimeoutMillis = 3_000),
            externalScope = this
        )

        val rejectJob = launch {
            while (true) {
                val incoming = receiverRepository.observeActive().first()
                    .firstOrNull { it.direction == TransferDirection.RECEIVE && it.state == TransferState.AWAITING_ACCEPTANCE }
                if (incoming != null) {
                    receiverRepository.transitionState(incoming.transferId, TransferState.FAILED, "rejected_by_receiver")
                    return@launch
                }
                delay(10)
            }
        }

        val transfer = engine.enqueueSend("session-1", "fake://source", "file.bin", content.size.toLong(), "application/octet-stream")!!
        val finalState = awaitSenderTerminal(senderRepository, transfer.transferId)
        rejectJob.cancel()

        assertEquals(TransferState.FAILED, finalState)
        assertEquals("rejected_by_receiver", senderRepository.find(transfer.transferId)!!.failureReason)
    }

    @Test
    fun `resuming an interrupted transfer completes from the receiver's authoritative offset, not from zero`() = runBlocking {
        val sessionStore = PairingSessionStore(iterations = 10)
        val receiverRepository = FakeTransferRepository()
        val port = startReceiver(sessionStore, receiverRepository)
        val httpClient = HttpClient(ClientCIO) { install(ClientContentNegotiation) { json() } }
        val token = pairedToken(sessionStore, peerDeviceId = "sender-device")

        val senderRepository = FakeTransferRepository()
        val peerSessionRegistry = PeerSessionRegistry(senderRepository)
        seedPeerSession(peerSessionRegistry, port, token)

        val content = Random(seed = 3).nextBytes(12_000) // 3 chunks of 4000
        val engine = TransferEngine(
            repository = senderRepository,
            reconciler = TransferReconciler(senderRepository),
            peerSessionRegistry = peerSessionRegistry,
            httpClient = TransferHttpClient(httpClient),
            chunkSender = ChunkSender(httpClient),
            sourceReader = FakeSourceReader(content),
            tuning = TransferTuning(chunkSizeBytes = 4_000, acceptancePollIntervalMillis = 20, acceptancePollTimeoutMillis = 3_000),
            externalScope = this
        )

        val acceptJob = autoAccept(receiverRepository)
        val transfer = engine.enqueueSend("session-1", "fake://source", "file.bin", content.size.toLong(), "application/octet-stream")!!

        // Wait until the receiver has durably committed the first chunk, then yank the rug: force
        // the SENDER's local record to INTERRUPTED without it ever finishing the send, simulating
        // a dropped connection/process death mid-transfer.
        withTimeout(3_000) {
            receiverRepository.observeAll().first { list ->
                (list.firstOrNull { it.transferId == transfer.transferId }?.committedBytes ?: 0L) >= 4_000L
            }
        }
        // Simulate a dropped connection: actually stop the in-flight job first (pause() cancels
        // it), then land on INTERRUPTED instead of PAUSED — without cancelling it, the original
        // job would still be running and resume()'s launchSendJob would just no-op since the
        // transfer is still (as far as activeJobs knows) already active.
        engine.pause(transfer.transferId)
        delay(100) // let the cancelled job's invokeOnCompletion actually free the activeJobs slot
        senderRepository.transitionState(transfer.transferId, TransferState.INTERRUPTED)
        acceptJob.cancel()

        engine.resume(transfer.transferId)

        val finalState = awaitSenderTerminal(senderRepository, transfer.transferId)

        assertEquals(TransferState.COMPLETED, finalState)
        assertEquals(content.toList(), File(tempFolder.root, "${transfer.transferId}.part").readBytes().toList())
    }

    @Test
    fun `cancelling a queued transfer never reaches the receiver`() = runBlocking {
        val sessionStore = PairingSessionStore(iterations = 10)
        val receiverRepository = FakeTransferRepository()
        val port = startReceiver(sessionStore, receiverRepository)
        val httpClient = HttpClient(ClientCIO) { install(ClientContentNegotiation) { json() } }
        val token = pairedToken(sessionStore, peerDeviceId = "sender-device")

        val senderRepository = FakeTransferRepository()
        val peerSessionRegistry = PeerSessionRegistry(senderRepository)
        seedPeerSession(peerSessionRegistry, port, token)

        // Occupy the only concurrency slot with a transfer nobody will ever accept, so the second
        // enqueue stays genuinely QUEUED long enough to cancel before it is ever drained.
        val blockerContent = byteArrayOf(1)
        val tuning = TransferTuning(maxConcurrentTransfers = 1, chunkSizeBytes = 4_000, acceptancePollIntervalMillis = 20, acceptancePollTimeoutMillis = 60_000)
        val engine = TransferEngine(
            repository = senderRepository,
            reconciler = TransferReconciler(senderRepository),
            peerSessionRegistry = peerSessionRegistry,
            httpClient = TransferHttpClient(httpClient),
            chunkSender = ChunkSender(httpClient),
            sourceReader = FakeSourceReader(blockerContent),
            tuning = tuning,
            externalScope = this
        )

        engine.enqueueSend("session-1", "fake://blocker", "blocker.bin", 1L, "application/octet-stream")
        val queuedTransfer = engine.enqueueSend("session-1", "fake://source", "file.bin", 1L, "application/octet-stream")!!

        // Give the drain loop a moment, then cancel the second transfer before any slot frees up.
        delay(150)
        assertEquals(TransferState.QUEUED, senderRepository.find(queuedTransfer.transferId)!!.state)
        engine.cancel(queuedTransfer.transferId)

        val finalState = awaitSenderTerminal(senderRepository, queuedTransfer.transferId, timeoutMs = 2_000)

        assertEquals(TransferState.CANCELLED, finalState)
        assertNull(receiverRepository.find(queuedTransfer.transferId))
    }

    @Test
    fun `enqueueSend returns null for an unknown session`() = runBlocking {
        val senderRepository = FakeTransferRepository()
        val peerSessionRegistry = PeerSessionRegistry(senderRepository)
        val engine = TransferEngine(
            repository = senderRepository,
            reconciler = TransferReconciler(senderRepository),
            peerSessionRegistry = peerSessionRegistry,
            httpClient = TransferHttpClient(HttpClient(ClientCIO)),
            chunkSender = ChunkSender(HttpClient(ClientCIO)),
            sourceReader = FakeSourceReader(byteArrayOf(1)),
            tuning = TransferTuning()
        )

        val result = engine.enqueueSend("no-such-session", "fake://source", "file.bin", 1L, "application/octet-stream")

        assertNull(result)
    }
}
