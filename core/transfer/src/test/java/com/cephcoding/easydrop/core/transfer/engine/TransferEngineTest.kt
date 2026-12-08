package com.cephcoding.easydrop.core.transfer.engine

import com.cephcoding.easydrop.core.network.crypto.PairingCrypto
import com.cephcoding.easydrop.core.network.model.ConnectionTarget
import com.cephcoding.easydrop.core.network.model.EASYDROP_PROTOCOL_VERSION
import com.cephcoding.easydrop.core.network.model.PairedSession
import com.cephcoding.easydrop.core.network.pairing.InitiateOutcome
import com.cephcoding.easydrop.core.network.pairing.PairingSessionStore
import com.cephcoding.easydrop.core.network.pairing.VerifyOutcome
import com.cephcoding.easydrop.core.transfer.client.TransferCreateOutcome
import com.cephcoding.easydrop.core.transfer.client.TransferHttpClient
import com.cephcoding.easydrop.core.transfer.crypto.TransferHashing
import com.cephcoding.easydrop.core.transfer.data.FakeTransferRepository
import com.cephcoding.easydrop.core.transfer.data.TransferReconciler
import com.cephcoding.easydrop.core.transfer.io.SourceFileMetadata
import com.cephcoding.easydrop.core.transfer.io.TransferSourceReader
import com.cephcoding.easydrop.core.transfer.io.TransferStaging
import com.cephcoding.easydrop.core.transfer.model.PeerSession
import com.cephcoding.easydrop.core.transfer.model.Transfer
import com.cephcoding.easydrop.core.transfer.model.TransferDirection
import com.cephcoding.easydrop.core.transfer.model.TransferMetadata
import com.cephcoding.easydrop.core.transfer.model.TransferState
import com.cephcoding.easydrop.core.transfer.model.TransferTuning
import com.cephcoding.easydrop.core.transfer.server.TransferAuthenticator
import com.cephcoding.easydrop.core.transfer.server.TransferCreateRequest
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
import java.io.RandomAccessFile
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

    /** Like [autoAccept] but keeps accepting every new incoming request for as long as it runs, for tests with multiple concurrent files. */
    private fun kotlinx.coroutines.CoroutineScope.autoAcceptAll(receiverRepository: FakeTransferRepository) = launch {
        val accepted = mutableSetOf<String>()
        while (true) {
            val incoming = receiverRepository.observeActive().first()
                .filter { it.direction == TransferDirection.RECEIVE && it.state == TransferState.AWAITING_ACCEPTANCE && it.transferId !in accepted }
            for (pending in incoming) {
                receiverRepository.transitionState(pending.transferId, TransferState.TRANSFERRING)
                accepted += pending.transferId
            }
            delay(10)
        }
    }

    /** One sender driving several independent files, keyed by sourceUri — mirrors multiple files queued from one user action. */
    private class MultiSourceReader(private val sources: Map<String, ByteArray>) : TransferSourceReader {
        override fun openStream(sourceUri: String, skipBytes: Long): InputStream {
            val stream = ByteArrayInputStream(sources.getValue(sourceUri))
            var remaining = skipBytes
            while (remaining > 0) {
                val skipped = stream.skip(remaining)
                if (skipped <= 0) break
                remaining -= skipped
            }
            return stream
        }
        override fun metadata(sourceUri: String) =
            SourceFileMetadata("file.bin", sources.getValue(sourceUri).size.toLong(), "application/octet-stream")
        override fun sha256(sourceUri: String): String = TransferHashing.sha256Hex(sources.getValue(sourceUri))
        override fun takePersistableReadPermission(sourceUri: String) = Unit
        override fun isReadable(sourceUri: String): Boolean = true
    }

    /** Declares a hash that never matches [content] — models a source file that changed (or was misread) between the hash computed at enqueue time and the bytes actually streamed during send. */
    private class MismatchedHashSourceReader(private val content: ByteArray) : TransferSourceReader {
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
        override fun sha256(sourceUri: String): String = TransferHashing.sha256Hex(byteArrayOf(0, 0, 0, 0))
        override fun takePersistableReadPermission(sourceUri: String) = Unit
        override fun isReadable(sourceUri: String): Boolean = true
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

    @Test
    fun `a large multi-megabyte file transfers completely and byte-for-byte correctly across many chunks`() = runBlocking {
        val sessionStore = PairingSessionStore(iterations = 10)
        val receiverRepository = FakeTransferRepository()
        val port = startReceiver(sessionStore, receiverRepository)
        val httpClient = HttpClient(ClientCIO) { install(ClientContentNegotiation) { json() } }
        val token = pairedToken(sessionStore, peerDeviceId = "sender-device")

        val senderRepository = FakeTransferRepository()
        val peerSessionRegistry = PeerSessionRegistry(senderRepository)
        seedPeerSession(peerSessionRegistry, port, token)

        val content = Random(seed = 42).nextBytes(8 * 1024 * 1024) // 8 MiB across 32 chunks
        val engine = TransferEngine(
            repository = senderRepository,
            reconciler = TransferReconciler(senderRepository),
            peerSessionRegistry = peerSessionRegistry,
            httpClient = TransferHttpClient(httpClient),
            chunkSender = ChunkSender(httpClient),
            sourceReader = FakeSourceReader(content),
            tuning = TransferTuning(chunkSizeBytes = 256 * 1024, acceptancePollIntervalMillis = 20, acceptancePollTimeoutMillis = 3_000),
            externalScope = this
        )

        val acceptJob = autoAccept(receiverRepository)
        val transfer = engine.enqueueSend("session-1", "fake://large-source", "large-file.bin", content.size.toLong(), "application/octet-stream")!!
        assertEquals(32, transfer.metadata.totalChunks)

        val finalState = awaitSenderTerminal(senderRepository, transfer.transferId, timeoutMs = 30_000)
        acceptJob.cancel()

        assertEquals(TransferState.COMPLETED, finalState)
        assertEquals(TransferState.COMPLETED, receiverRepository.find(transfer.transferId)!!.state)
        // .toList() on 8 MiB would box every byte — contentEquals compares the raw arrays directly.
        assertTrue(content.contentEquals(File(tempFolder.root, "${transfer.transferId}.part").readBytes()))
    }

    @Test
    fun `multiple concurrent file transfers to the same peer all complete independently, correctly, and within the concurrency limit`() = runBlocking {
        val sessionStore = PairingSessionStore(iterations = 10)
        val receiverRepository = FakeTransferRepository()
        val port = startReceiver(sessionStore, receiverRepository)
        val httpClient = HttpClient(ClientCIO) { install(ClientContentNegotiation) { json() } }
        val token = pairedToken(sessionStore, peerDeviceId = "sender-device")

        val senderRepository = FakeTransferRepository()
        val peerSessionRegistry = PeerSessionRegistry(senderRepository)
        seedPeerSession(peerSessionRegistry, port, token)

        val sources = (1..4).associate { i -> "fake://source-$i" to Random(seed = 100L + i).nextBytes(12_000) }
        val tuning = TransferTuning(maxConcurrentTransfers = 2, chunkSizeBytes = 4_000, acceptancePollIntervalMillis = 20, acceptancePollTimeoutMillis = 5_000)
        val engine = TransferEngine(
            repository = senderRepository,
            reconciler = TransferReconciler(senderRepository),
            peerSessionRegistry = peerSessionRegistry,
            httpClient = TransferHttpClient(httpClient),
            chunkSender = ChunkSender(httpClient),
            sourceReader = MultiSourceReader(sources),
            tuning = tuning,
            externalScope = this
        )

        val acceptJob = autoAcceptAll(receiverRepository)
        val activeStates = setOf(TransferState.CONNECTING, TransferState.AWAITING_ACCEPTANCE, TransferState.TRANSFERRING, TransferState.VERIFYING)
        var maxObservedConcurrency = 0
        val watcherJob = launch {
            while (true) {
                val activeCount = senderRepository.observeAll().first().count { it.state in activeStates }
                if (activeCount > maxObservedConcurrency) maxObservedConcurrency = activeCount
                delay(5)
            }
        }

        val transfers = sources.keys.mapIndexed { index, uri ->
            engine.enqueueSend("session-1", uri, "file-$index.bin", sources.getValue(uri).size.toLong(), "application/octet-stream")!!
        }

        val finalStates = transfers.map { it.transferId to awaitSenderTerminal(senderRepository, it.transferId, timeoutMs = 15_000) }
        acceptJob.cancel()
        watcherJob.cancel()

        finalStates.forEach { (_, state) -> assertEquals(TransferState.COMPLETED, state) }
        transfers.forEach { transfer ->
            val expected = sources.getValue(transfer.sourceUri!!)
            val actual = File(tempFolder.root, "${transfer.transferId}.part").readBytes()
            assertTrue("content mismatch for ${transfer.transferId}", expected.contentEquals(actual))
        }
        assertTrue(
            "observed $maxObservedConcurrency concurrently active sends, expected at most ${tuning.maxConcurrentTransfers}",
            maxObservedConcurrency <= tuning.maxConcurrentTransfers
        )
    }

    @Test
    fun `sender recovers after the receiver becomes unreachable mid-transfer and reconnects on a new port`() = runBlocking {
        val sessionStore = PairingSessionStore(iterations = 10)
        val receiverRepository = FakeTransferRepository()
        val portA = startReceiver(sessionStore, receiverRepository)
        val serverA = servers.last()
        val httpClient = HttpClient(ClientCIO) { install(ClientContentNegotiation) { json() } }
        val token = pairedToken(sessionStore, peerDeviceId = "sender-device")

        val senderRepository = FakeTransferRepository()
        val peerSessionRegistry = PeerSessionRegistry(senderRepository)
        seedPeerSession(peerSessionRegistry, portA, token)

        val content = Random(seed = 55).nextBytes(16_000) // 4 chunks of 4000
        val tuning = TransferTuning(chunkSizeBytes = 4_000, acceptancePollIntervalMillis = 20, acceptancePollTimeoutMillis = 3_000)
        val engine = TransferEngine(
            repository = senderRepository,
            reconciler = TransferReconciler(senderRepository),
            peerSessionRegistry = peerSessionRegistry,
            httpClient = TransferHttpClient(httpClient),
            chunkSender = ChunkSender(httpClient),
            sourceReader = FakeSourceReader(content),
            tuning = tuning,
            externalScope = this
        )

        val acceptJob = autoAccept(receiverRepository)
        val transfer = engine.enqueueSend("session-1", "fake://source", "file.bin", content.size.toLong(), "application/octet-stream")!!

        withTimeout(3_000) {
            receiverRepository.observeAll().first { list ->
                (list.firstOrNull { it.transferId == transfer.transferId }?.committedBytes ?: 0L) >= 4_000L
            }
        }

        // A genuine network drop, not a simulated pause — stop the actual socket the sender is
        // talking to. The next chunk PUT must fail at the real transport layer, not via a test hook.
        serverA.stop(gracePeriodMillis = 0, timeoutMillis = 200)
        servers.remove(serverA)

        withTimeout(3_000) {
            senderRepository.observeAll().first { list -> list.any { it.transferId == transfer.transferId && it.state == TransferState.INTERRUPTED } }
        }
        acceptJob.cancel()

        // Reconnect: a fresh server on a new ephemeral port, same receiver repository and staging
        // dir (the receiving device's own process never died, only the connection dropped) —
        // mirrors what NSD re-resolution hands the sender after a Wi-Fi hiccup.
        val portB = startReceiver(sessionStore, receiverRepository)
        assertTrue(portB != portA)
        seedPeerSession(peerSessionRegistry, portB, token)

        engine.resume(transfer.transferId)
        val finalState = awaitSenderTerminal(senderRepository, transfer.transferId)

        assertEquals(TransferState.COMPLETED, finalState)
        assertEquals(content.toList(), File(tempFolder.root, "${transfer.transferId}.part").readBytes().toList())
        // A real socket drop can genuinely lose an ack after the receiver already durably wrote
        // that chunk (the write+commit succeeds server-side, but the response never makes it back
        // before the connection dies) — resume correctly treats that chunk as already-committed and
        // never re-sends it, so the sender's own local commit count can legitimately be one short of
        // totalChunks without anything being wrong. What would indicate an actual retransmission bug
        // is going OVER totalChunks (committing the same chunk twice) or significantly under it.
        val commits = senderRepository.commitChunkCalls.count { it.first == transfer.transferId }
        assertTrue("expected $commits to be 3 or 4 commits (at most one legitimately lost ack), see comment above", commits in 3..4)
    }

    @Test
    fun `a sender process killed mid-transfer is reconciled to INTERRUPTED on restart and resumes without retransmitting committed chunks`() = runBlocking {
        val sessionStore = PairingSessionStore(iterations = 10)
        val receiverRepository = FakeTransferRepository()
        val port = startReceiver(sessionStore, receiverRepository)
        val httpClient = HttpClient(ClientCIO) { install(ClientContentNegotiation) { json() } }
        val token = pairedToken(sessionStore, peerDeviceId = "sender-device")
        val target = ConnectionTarget("127.0.0.1", port, "Receiver", "receiver-device")
        val transferHttpClient = TransferHttpClient(httpClient)
        val chunkSender = ChunkSender(httpClient)

        val content = Random(seed = 71).nextBytes(12_000) // 3 chunks of 4000
        val transferId = "crash-test-transfer"
        val expectedSha256 = TransferHashing.sha256Hex(content)
        val metadata = TransferMetadata(
            fileName = "file.bin",
            sizeBytes = content.size.toLong(),
            mimeType = "application/octet-stream",
            chunkSizeBytes = 4_000,
            totalChunks = 3,
            expectedSha256 = expectedSha256
        )

        // Deterministically put 2 of 3 chunks already durably committed on the receiver, driving
        // the real wire protocol directly rather than racing a live TransferEngine's send loop to
        // land a pause() at exactly the right instant.
        val createOutcome = transferHttpClient.create(
            target,
            token,
            TransferCreateRequest(transferId, metadata.fileName, metadata.sizeBytes, metadata.mimeType, metadata.chunkSizeBytes, metadata.totalChunks, metadata.expectedSha256, EASYDROP_PROTOCOL_VERSION)
        )
        check(createOutcome is TransferCreateOutcome.Success)
        receiverRepository.transitionState(transferId, TransferState.TRANSFERRING)
        for (index in 0 until 2) {
            val offset = index * 4_000L
            val result = ByteArrayInputStream(content, offset.toInt(), 4_000).use { stream ->
                chunkSender.sendChunk(transferHttpClient.chunkUrl(target, transferId, index), token, offset, 4_000L, stream)
            }
            check(result is ChunkSendResult.Acknowledged) { "chunk $index failed: $result" }
        }
        assertEquals(8_000L, receiverRepository.find(transferId)!!.committedBytes)

        // The sender's own persisted row, exactly as a real kill -9 would leave it: still
        // TRANSFERRING (the exception/pause handling that would move it to INTERRUPTED never got a
        // chance to run), with committedBytes matching what was durably sent above.
        val senderRepository = FakeTransferRepository()
        val peerSessionRegistry = PeerSessionRegistry(senderRepository)
        seedPeerSession(peerSessionRegistry, port, token)
        val now = System.currentTimeMillis()
        senderRepository.insert(
            Transfer(
                transferId = transferId,
                peerDeviceId = "receiver-device",
                peerDeviceName = "Receiver",
                direction = TransferDirection.SEND,
                metadata = metadata,
                state = TransferState.TRANSFERRING,
                committedBytes = 8_000L,
                sourceUri = "fake://source",
                stagingPath = null,
                destinationUri = null,
                failureReason = null,
                createdAt = now,
                updatedAt = now
            )
        )

        // "Restart": the only engine instance in this test, wired to the repository above exactly
        // as it would be rebuilt from a persisted Room database after a real process death.
        val engine = TransferEngine(
            repository = senderRepository,
            reconciler = TransferReconciler(senderRepository),
            peerSessionRegistry = peerSessionRegistry,
            httpClient = transferHttpClient,
            chunkSender = chunkSender,
            sourceReader = FakeSourceReader(content),
            tuning = TransferTuning(chunkSizeBytes = 4_000, acceptancePollIntervalMillis = 20, acceptancePollTimeoutMillis = 3_000),
            externalScope = this
        )
        engine.initialize()
        assertEquals(TransferState.INTERRUPTED, senderRepository.find(transferId)!!.state)

        engine.resume(transferId)
        val finalState = awaitSenderTerminal(senderRepository, transferId)

        assertEquals(TransferState.COMPLETED, finalState)
        assertEquals(content.toList(), File(tempFolder.root, "$transferId.part").readBytes().toList())
        // Exactly one commit from this engine instance — proof the resumed send only pushed the
        // one remaining chunk, not a retransmission of the two already durably committed above.
        assertEquals(1, senderRepository.commitChunkCalls.count { it.first == transferId })
    }

    @Test
    fun `a real end-to-end transfer fails as checksum_mismatch when the sent bytes do not match the declared hash`() = runBlocking {
        val sessionStore = PairingSessionStore(iterations = 10)
        val receiverRepository = FakeTransferRepository()
        val port = startReceiver(sessionStore, receiverRepository)
        val httpClient = HttpClient(ClientCIO) { install(ClientContentNegotiation) { json() } }
        val token = pairedToken(sessionStore, peerDeviceId = "sender-device")

        val senderRepository = FakeTransferRepository()
        val peerSessionRegistry = PeerSessionRegistry(senderRepository)
        seedPeerSession(peerSessionRegistry, port, token)

        val content = Random(seed = 13).nextBytes(8_000) // 2 chunks of 4000
        val engine = TransferEngine(
            repository = senderRepository,
            reconciler = TransferReconciler(senderRepository),
            peerSessionRegistry = peerSessionRegistry,
            httpClient = TransferHttpClient(httpClient),
            chunkSender = ChunkSender(httpClient),
            sourceReader = MismatchedHashSourceReader(content),
            tuning = TransferTuning(chunkSizeBytes = 4_000, acceptancePollIntervalMillis = 20, acceptancePollTimeoutMillis = 3_000),
            externalScope = this
        )

        val acceptJob = autoAccept(receiverRepository)
        val transfer = engine.enqueueSend("session-1", "fake://source", "file.bin", content.size.toLong(), "application/octet-stream")!!

        val finalState = awaitSenderTerminal(senderRepository, transfer.transferId)
        acceptJob.cancel()

        assertEquals(TransferState.FAILED, finalState)
        assertEquals("checksum_mismatch", senderRepository.find(transfer.transferId)!!.failureReason)
        assertEquals(TransferState.FAILED, receiverRepository.find(transfer.transferId)!!.state)
    }

    @Test
    fun `receiver app restart with uncommitted staged bytes is reconciled and the transfer still completes correctly afterward`() = runBlocking {
        val sessionStore = PairingSessionStore(iterations = 10)
        val receiverRepository = FakeTransferRepository()
        val portA = startReceiver(sessionStore, receiverRepository)
        val serverA = servers.last()
        val httpClient = HttpClient(ClientCIO) { install(ClientContentNegotiation) { json() } }
        val token = pairedToken(sessionStore, peerDeviceId = "sender-device")

        val senderRepository = FakeTransferRepository()
        val peerSessionRegistry = PeerSessionRegistry(senderRepository)
        seedPeerSession(peerSessionRegistry, portA, token)

        val content = Random(seed = 88).nextBytes(16_000) // 4 chunks of 4000
        val tuning = TransferTuning(chunkSizeBytes = 4_000, acceptancePollIntervalMillis = 20, acceptancePollTimeoutMillis = 3_000)
        val engine = TransferEngine(
            repository = senderRepository,
            reconciler = TransferReconciler(senderRepository),
            peerSessionRegistry = peerSessionRegistry,
            httpClient = TransferHttpClient(httpClient),
            chunkSender = ChunkSender(httpClient),
            sourceReader = FakeSourceReader(content),
            tuning = tuning,
            externalScope = this
        )

        val acceptJob = autoAccept(receiverRepository)
        val transfer = engine.enqueueSend("session-1", "fake://source", "file.bin", content.size.toLong(), "application/octet-stream")!!

        withTimeout(3_000) {
            receiverRepository.observeAll().first { list ->
                (list.firstOrNull { it.transferId == transfer.transferId }?.committedBytes ?: 0L) >= 4_000L
            }
        }

        serverA.stop(gracePeriodMillis = 0, timeoutMillis = 200)
        servers.remove(serverA)
        withTimeout(3_000) {
            senderRepository.observeAll().first { list -> list.any { it.transferId == transfer.transferId && it.state == TransferState.INTERRUPTED } }
        }
        acceptJob.cancel()
        assertEquals(TransferState.TRANSFERRING, receiverRepository.find(transfer.transferId)!!.state)

        // Simulate exactly what a crash between fsync and the DB commit leaves behind: extra bytes
        // physically on disk (from a chunk write that completed its fsync) that the DB was never
        // told about — this is the scenario TransferReconciler exists to resolve, now exercised
        // against a file a real ChunkReceiver actually wrote, not a hand-constructed fixture. Based
        // on the actually-observed committedBytes (not a hardcoded guess) so this stays correct
        // regardless of exactly how many chunks the real race above let through before the drop.
        val committedBeforeCrash = receiverRepository.find(transfer.transferId)!!.committedBytes
        val stagingFile = File(tempFolder.root, "${transfer.transferId}.part")
        val corruptedLength = committedBeforeCrash + 900L
        RandomAccessFile(stagingFile, "rw").use { it.setLength(corruptedLength) }
        assertEquals(corruptedLength, stagingFile.length())

        // "Restart": a real receiver-side TransferEngine (not a bare TransferReconciler) wired to
        // the same repository and staging dir — the only two things a real device restart actually
        // preserves. initialize() alone only reconciles; a RECEIVE-direction row stays INTERRUPTED
        // until something — a user action or this engine's own resume() — explicitly puts it back
        // to TRANSFERRING, exactly like the SEND side needs an explicit resume() too.
        val receiverEngine = TransferEngine(
            repository = receiverRepository,
            reconciler = TransferReconciler(receiverRepository),
            peerSessionRegistry = PeerSessionRegistry(receiverRepository),
            httpClient = TransferHttpClient(httpClient),
            chunkSender = ChunkSender(httpClient),
            sourceReader = FakeSourceReader(content),
            tuning = TransferTuning(),
            externalScope = this
        )
        receiverEngine.initialize()

        assertEquals(committedBeforeCrash, stagingFile.length())
        assertEquals(TransferState.INTERRUPTED, receiverRepository.find(transfer.transferId)!!.state)

        receiverEngine.resume(transfer.transferId)
        // resume() dispatches onto the engine's own scope and returns immediately — await the
        // actual transition rather than asserting right away, same as every other async engine
        // call in this file (e.g. pause()'s "let the cancelled job's invokeOnCompletion actually
        // free the activeJobs slot" above). Critical to do this *before* driving the sender's own
        // resume() below: if the sender's idempotent create() races ahead and observes the receiver
        // still at INTERRUPTED, it adopts that state itself and gets permanently stuck (INTERRUPTED
        // has no automatic path back to AWAITING_ACCEPTANCE/TRANSFERRING on the sender side).
        withTimeout(2_000) {
            receiverRepository.observeAll().first { list ->
                list.any { it.transferId == transfer.transferId && it.state == TransferState.TRANSFERRING }
            }
        }

        val portB = startReceiver(sessionStore, receiverRepository)
        assertTrue(portB != portA)
        seedPeerSession(peerSessionRegistry, portB, token)

        engine.resume(transfer.transferId)
        val finalState = awaitSenderTerminal(senderRepository, transfer.transferId)

        assertEquals(TransferState.COMPLETED, finalState)
        assertEquals(content.toList(), stagingFile.readBytes().toList())
    }
}
