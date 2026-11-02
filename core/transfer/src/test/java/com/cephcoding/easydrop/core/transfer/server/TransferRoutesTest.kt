package com.cephcoding.easydrop.core.transfer.server

import com.cephcoding.easydrop.core.network.crypto.PairingCrypto
import com.cephcoding.easydrop.core.network.model.EASYDROP_PROTOCOL_VERSION
import com.cephcoding.easydrop.core.network.pairing.PairingSessionStore
import com.cephcoding.easydrop.core.network.pairing.VerifyOutcome
import com.cephcoding.easydrop.core.transfer.crypto.TransferHashing
import com.cephcoding.easydrop.core.transfer.data.FakeTransferRepository
import com.cephcoding.easydrop.core.transfer.engine.ChunkReceiver
import com.cephcoding.easydrop.core.transfer.engine.TransferVerifier
import com.cephcoding.easydrop.core.transfer.io.TransferStaging
import com.cephcoding.easydrop.core.transfer.model.TransferState
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation as ClientContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation as ServerContentNegotiation
import io.ktor.server.testing.testApplication
import java.io.File
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

class TransferRoutesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeStaging(private val dir: File, private val available: Long = Long.MAX_VALUE) : TransferStaging {
        override fun stagingFile(transferId: String): File = File(dir, "$transferId.part")
        override fun availableBytes(): Long = available
    }

    /** Runs a real initiate+verify handshake so tests get a genuine token, not a hand-rolled fake. */
    private suspend fun pairedToken(sessionStore: PairingSessionStore, peerDeviceId: String = "peer-1"): String {
        val clientNonce = PairingCrypto.generateNonce()
        val initiated = sessionStore.initiate(
            remoteAddress = "127.0.0.1",
            clientNonce = clientNonce,
            initiatorDeviceId = peerDeviceId,
            initiatorDeviceName = "Peer One"
        )
        check(initiated is com.cephcoding.easydrop.core.network.pairing.InitiateOutcome.Created)
        val pin = sessionStore.currentPin.value!!
        val derivedKey = PairingCrypto.deriveKey(pin, initiated.salt, initiated.iterations)
        val proof = PairingCrypto.clientProof(derivedKey, clientNonce, initiated.serverNonce, initiated.sessionId)
        val outcome = sessionStore.verify("127.0.0.1", initiated.sessionId, proof)
        check(outcome is VerifyOutcome.Success)
        return encode(outcome.sessionToken)
    }

    private fun Application.installTransfer(
        sessionStore: PairingSessionStore,
        repository: FakeTransferRepository,
        staging: TransferStaging,
        chunkReceiver: ChunkReceiver = ChunkReceiver()
    ) {
        install(ServerContentNegotiation) { json() }
        val authenticator = TransferAuthenticator(sessionStore, repository)
        val verifier = TransferVerifier(repository)
        transferRoutes(authenticator, repository, staging, chunkReceiver, verifier, EASYDROP_PROTOCOL_VERSION)
    }

    private fun createRequest(transferId: String = "t1", sizeBytes: Long = 10L, chunkSizeBytes: Int = 4) =
        TransferCreateRequest(
            transferId = transferId,
            fileName = "photo.jpg",
            sizeBytes = sizeBytes,
            mimeType = "image/jpeg",
            chunkSizeBytes = chunkSizeBytes,
            totalChunks = ((sizeBytes + chunkSizeBytes - 1) / chunkSizeBytes).toInt(),
            expectedSha256 = "a".repeat(64),
            protocolVersion = EASYDROP_PROTOCOL_VERSION
        )

    @Test
    fun `create without a token is rejected`() = testApplication {
        val sessionStore = PairingSessionStore(iterations = 10)
        val repository = FakeTransferRepository()
        application { installTransfer(sessionStore, repository, FakeStaging(tempFolder.root)) }
        val client = createClient { install(ClientContentNegotiation) { json() } }

        val response = client.post("/transfer/create") {
            contentType(ContentType.Application.Json)
            setBody(createRequest())
        }

        assertEquals(HttpStatusCode.Unauthorized, response.status)
    }

    @Test
    fun `create with a valid token succeeds and transfer starts awaiting acceptance`() = testApplication {
        val sessionStore = PairingSessionStore(iterations = 10)
        val repository = FakeTransferRepository()
        application { installTransfer(sessionStore, repository, FakeStaging(tempFolder.root)) }
        val client = createClient { install(ClientContentNegotiation) { json() } }
        val token = pairedToken(sessionStore)

        val response = client.post("/transfer/create") {
            contentType(ContentType.Application.Json)
            header(TransferHeaders.TOKEN, token)
            setBody(createRequest())
        }

        assertEquals(HttpStatusCode.OK, response.status)
        val body = response.body<TransferCreateResponse>()
        assertEquals("t1", body.transferId)
        assertEquals(TransferState.AWAITING_ACCEPTANCE.name, body.state)
    }

    @Test
    fun `create rejects a protocol version mismatch`() = testApplication {
        val sessionStore = PairingSessionStore(iterations = 10)
        val repository = FakeTransferRepository()
        application { installTransfer(sessionStore, repository, FakeStaging(tempFolder.root)) }
        val client = createClient { install(ClientContentNegotiation) { json() } }
        val token = pairedToken(sessionStore)

        val response = client.post("/transfer/create") {
            contentType(ContentType.Application.Json)
            header(TransferHeaders.TOKEN, token)
            setBody(createRequest().copy(protocolVersion = EASYDROP_PROTOCOL_VERSION + 1))
        }

        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertEquals("protocol_version_mismatch", response.body<TransferErrorResponse>().reason)
    }

    @Test
    fun `create rejects a mismatched chunk count`() = testApplication {
        val sessionStore = PairingSessionStore(iterations = 10)
        val repository = FakeTransferRepository()
        application { installTransfer(sessionStore, repository, FakeStaging(tempFolder.root)) }
        val client = createClient { install(ClientContentNegotiation) { json() } }
        val token = pairedToken(sessionStore)

        val response = client.post("/transfer/create") {
            contentType(ContentType.Application.Json)
            header(TransferHeaders.TOKEN, token)
            setBody(createRequest().copy(totalChunks = 999))
        }

        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertEquals("invalid_chunk_count", response.body<TransferErrorResponse>().reason)
    }

    @Test
    fun `create rejects a path-traversal file name but keeps a safe display remainder`() = testApplication {
        val sessionStore = PairingSessionStore(iterations = 10)
        val repository = FakeTransferRepository()
        application { installTransfer(sessionStore, repository, FakeStaging(tempFolder.root)) }
        val client = createClient { install(ClientContentNegotiation) { json() } }
        val token = pairedToken(sessionStore)

        val response = client.post("/transfer/create") {
            contentType(ContentType.Application.Json)
            header(TransferHeaders.TOKEN, token)
            setBody(createRequest().copy(fileName = "../../etc/passwd"))
        }

        assertEquals(HttpStatusCode.OK, response.status)
        val stored = repository.find("t1")!!
        assertNotEquals("../../etc/passwd", stored.metadata.fileName)
        assertEquals("etcpasswd", stored.metadata.fileName)
    }

    @Test
    fun `create rejects an empty file name after sanitization`() = testApplication {
        val sessionStore = PairingSessionStore(iterations = 10)
        val repository = FakeTransferRepository()
        application { installTransfer(sessionStore, repository, FakeStaging(tempFolder.root)) }
        val client = createClient { install(ClientContentNegotiation) { json() } }
        val token = pairedToken(sessionStore)

        val response = client.post("/transfer/create") {
            contentType(ContentType.Application.Json)
            header(TransferHeaders.TOKEN, token)
            setBody(createRequest().copy(fileName = "../"))
        }

        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertEquals("invalid_file_name", response.body<TransferErrorResponse>().reason)
    }

    @Test
    fun `create is idempotent for a retried identical request`() = testApplication {
        val sessionStore = PairingSessionStore(iterations = 10)
        val repository = FakeTransferRepository()
        application { installTransfer(sessionStore, repository, FakeStaging(tempFolder.root)) }
        val client = createClient { install(ClientContentNegotiation) { json() } }
        val token = pairedToken(sessionStore)

        val first = client.post("/transfer/create") {
            contentType(ContentType.Application.Json)
            header(TransferHeaders.TOKEN, token)
            setBody(createRequest())
        }
        val second = client.post("/transfer/create") {
            contentType(ContentType.Application.Json)
            header(TransferHeaders.TOKEN, token)
            setBody(createRequest())
        }

        assertEquals(HttpStatusCode.OK, first.status)
        assertEquals(HttpStatusCode.OK, second.status)
    }

    @Test
    fun `create rejects a reused transfer id with different metadata`() = testApplication {
        val sessionStore = PairingSessionStore(iterations = 10)
        val repository = FakeTransferRepository()
        application { installTransfer(sessionStore, repository, FakeStaging(tempFolder.root)) }
        val client = createClient { install(ClientContentNegotiation) { json() } }
        val token = pairedToken(sessionStore)

        client.post("/transfer/create") {
            contentType(ContentType.Application.Json)
            header(TransferHeaders.TOKEN, token)
            setBody(createRequest())
        }
        val second = client.post("/transfer/create") {
            contentType(ContentType.Application.Json)
            header(TransferHeaders.TOKEN, token)
            setBody(createRequest(sizeBytes = 999))
        }

        assertEquals(HttpStatusCode.Conflict, second.status)
    }

    @Test
    fun `create rejects when staging has insufficient space`() = testApplication {
        val sessionStore = PairingSessionStore(iterations = 10)
        val repository = FakeTransferRepository()
        application { installTransfer(sessionStore, repository, FakeStaging(tempFolder.root, available = 1L)) }
        val client = createClient { install(ClientContentNegotiation) { json() } }
        val token = pairedToken(sessionStore)

        val response = client.post("/transfer/create") {
            contentType(ContentType.Application.Json)
            header(TransferHeaders.TOKEN, token)
            setBody(createRequest(sizeBytes = 10_000L, chunkSizeBytes = 1024))
        }

        assertEquals(507, response.status.value)
    }

    @Test
    fun `chunk upload happy path writes bytes and acknowledges`() = testApplication {
        val sessionStore = PairingSessionStore(iterations = 10)
        val repository = FakeTransferRepository()
        application { installTransfer(sessionStore, repository, FakeStaging(tempFolder.root)) }
        val client = createClient { install(ClientContentNegotiation) { json() } }
        val token = pairedToken(sessionStore)

        client.post("/transfer/create") {
            contentType(ContentType.Application.Json)
            header(TransferHeaders.TOKEN, token)
            setBody(createRequest(sizeBytes = 10L, chunkSizeBytes = 4))
        }
        // The actual accept flow is a local engine call (see TransferRoutes doc comment); force it here.
        repository.transitionState("t1", TransferState.TRANSFERRING)

        val payload = byteArrayOf(1, 2, 3, 4)
        val response = client.put("/transfer/t1/chunk/0") {
            header(TransferHeaders.TOKEN, token)
            header(TransferHeaders.OFFSET, "0")
            header("Content-Length", "4")
            setBody(payload)
        }

        assertEquals(HttpStatusCode.OK, response.status)
        val ack = response.body<ChunkAckResponse>()
        assertEquals(0, ack.index)
        assertEquals(4L, ack.committedBytes)
        assertEquals(4L, File(tempFolder.root, "t1.part").length())
        assertEquals(TransferHashing.sha256Hex(payload), ack.chunkSha256)
    }

    @Test
    fun `sending every chunk completes the transfer only after verification matches`() = testApplication {
        val sessionStore = PairingSessionStore(iterations = 10)
        val repository = FakeTransferRepository()
        application { installTransfer(sessionStore, repository, FakeStaging(tempFolder.root)) }
        val client = createClient { install(ClientContentNegotiation) { json() } }
        val token = pairedToken(sessionStore)

        val fileBytes = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9) // 9 bytes, chunk size 4 -> 3 chunks (4,4,1)
        val expectedSha256 = TransferHashing.sha256Hex(fileBytes)

        client.post("/transfer/create") {
            contentType(ContentType.Application.Json)
            header(TransferHeaders.TOKEN, token)
            setBody(createRequest(sizeBytes = 9L, chunkSizeBytes = 4).copy(expectedSha256 = expectedSha256))
        }
        repository.transitionState("t1", TransferState.TRANSFERRING)

        for (index in 0..2) {
            val offset = index * 4
            val chunk = fileBytes.copyOfRange(offset, minOf(offset + 4, fileBytes.size))
            val response = client.put("/transfer/t1/chunk/$index") {
                header(TransferHeaders.TOKEN, token)
                header(TransferHeaders.OFFSET, offset.toString())
                header("Content-Length", chunk.size.toString())
                setBody(chunk)
            }
            assertEquals(HttpStatusCode.OK, response.status)
        }

        val finalTransfer = repository.find("t1")!!
        assertEquals(TransferState.COMPLETED, finalTransfer.state)
        assertEquals(fileBytes.toList(), File(tempFolder.root, "t1.part").readBytes().toList())
    }

    @Test
    fun `a corrupted final file is failed, never completed`() = testApplication {
        val sessionStore = PairingSessionStore(iterations = 10)
        val repository = FakeTransferRepository()
        application { installTransfer(sessionStore, repository, FakeStaging(tempFolder.root)) }
        val client = createClient { install(ClientContentNegotiation) { json() } }
        val token = pairedToken(sessionStore)

        client.post("/transfer/create") {
            contentType(ContentType.Application.Json)
            header(TransferHeaders.TOKEN, token)
            // expectedSha256 deliberately doesn't match what will actually be sent.
            setBody(createRequest(sizeBytes = 4L, chunkSizeBytes = 4).copy(expectedSha256 = "a".repeat(64)))
        }
        repository.transitionState("t1", TransferState.TRANSFERRING)

        client.put("/transfer/t1/chunk/0") {
            header(TransferHeaders.TOKEN, token)
            header(TransferHeaders.OFFSET, "0")
            header("Content-Length", "4")
            setBody(byteArrayOf(1, 2, 3, 4))
        }

        val finalTransfer = repository.find("t1")!!
        assertEquals(TransferState.FAILED, finalTransfer.state)
        assertEquals("checksum_mismatch", finalTransfer.failureReason)
    }

    @Test
    fun `duplicate chunk is acknowledged idempotently without rewriting`() = testApplication {
        val sessionStore = PairingSessionStore(iterations = 10)
        val repository = FakeTransferRepository()
        application { installTransfer(sessionStore, repository, FakeStaging(tempFolder.root)) }
        val client = createClient { install(ClientContentNegotiation) { json() } }
        val token = pairedToken(sessionStore)

        client.post("/transfer/create") {
            contentType(ContentType.Application.Json)
            header(TransferHeaders.TOKEN, token)
            setBody(createRequest(sizeBytes = 10L, chunkSizeBytes = 4))
        }
        repository.transitionState("t1", TransferState.TRANSFERRING)

        suspend fun putChunk() = client.put("/transfer/t1/chunk/0") {
            header(TransferHeaders.TOKEN, token)
            header(TransferHeaders.OFFSET, "0")
            header("Content-Length", "4")
            setBody(byteArrayOf(1, 2, 3, 4))
        }

        val first = putChunk()
        val second = putChunk()

        assertEquals(HttpStatusCode.OK, first.status)
        assertEquals(HttpStatusCode.OK, second.status)
        assertEquals(4L, second.body<ChunkAckResponse>().committedBytes)
    }

    @Test
    fun `out of order chunk ahead of committed progress is rejected`() = testApplication {
        val sessionStore = PairingSessionStore(iterations = 10)
        val repository = FakeTransferRepository()
        application { installTransfer(sessionStore, repository, FakeStaging(tempFolder.root)) }
        val client = createClient { install(ClientContentNegotiation) { json() } }
        val token = pairedToken(sessionStore)

        client.post("/transfer/create") {
            contentType(ContentType.Application.Json)
            header(TransferHeaders.TOKEN, token)
            setBody(createRequest(sizeBytes = 10L, chunkSizeBytes = 4))
        }
        repository.transitionState("t1", TransferState.TRANSFERRING)

        // Chunk index 1 (offset 4) before index 0 has ever been committed (committedBytes still 0).
        val response = client.put("/transfer/t1/chunk/1") {
            header(TransferHeaders.TOKEN, token)
            header(TransferHeaders.OFFSET, "4")
            header("Content-Length", "4")
            setBody(byteArrayOf(5, 6, 7, 8))
        }

        assertEquals(HttpStatusCode.Conflict, response.status)
        assertEquals("out_of_order_chunk", response.body<TransferErrorResponse>().reason)
    }

    @Test
    fun `chunk with wrong offset for its index is rejected`() = testApplication {
        val sessionStore = PairingSessionStore(iterations = 10)
        val repository = FakeTransferRepository()
        application { installTransfer(sessionStore, repository, FakeStaging(tempFolder.root)) }
        val client = createClient { install(ClientContentNegotiation) { json() } }
        val token = pairedToken(sessionStore)

        client.post("/transfer/create") {
            contentType(ContentType.Application.Json)
            header(TransferHeaders.TOKEN, token)
            setBody(createRequest(sizeBytes = 10L, chunkSizeBytes = 4))
        }
        repository.transitionState("t1", TransferState.TRANSFERRING)

        val response = client.put("/transfer/t1/chunk/0") {
            header(TransferHeaders.TOKEN, token)
            header(TransferHeaders.OFFSET, "999") // wrong — index 0 must be offset 0
            header("Content-Length", "4")
            setBody(byteArrayOf(1, 2, 3, 4))
        }

        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertEquals("invalid_offset", response.body<TransferErrorResponse>().reason)
    }

    @Test
    fun `chunk index outside the valid range is rejected`() = testApplication {
        val sessionStore = PairingSessionStore(iterations = 10)
        val repository = FakeTransferRepository()
        application { installTransfer(sessionStore, repository, FakeStaging(tempFolder.root)) }
        val client = createClient { install(ClientContentNegotiation) { json() } }
        val token = pairedToken(sessionStore)

        client.post("/transfer/create") {
            contentType(ContentType.Application.Json)
            header(TransferHeaders.TOKEN, token)
            setBody(createRequest(sizeBytes = 10L, chunkSizeBytes = 4)) // totalChunks = 3 (indices 0..2)
        }
        repository.transitionState("t1", TransferState.TRANSFERRING)

        val response = client.put("/transfer/t1/chunk/99") {
            header(TransferHeaders.TOKEN, token)
            header(TransferHeaders.OFFSET, "396")
            header("Content-Length", "4")
            setBody(byteArrayOf(1, 2, 3, 4))
        }

        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertEquals("invalid_chunk_index", response.body<TransferErrorResponse>().reason)
    }

    @Test
    fun `chunk upload before acceptance is rejected`() = testApplication {
        val sessionStore = PairingSessionStore(iterations = 10)
        val repository = FakeTransferRepository()
        application { installTransfer(sessionStore, repository, FakeStaging(tempFolder.root)) }
        val client = createClient { install(ClientContentNegotiation) { json() } }
        val token = pairedToken(sessionStore)

        client.post("/transfer/create") {
            contentType(ContentType.Application.Json)
            header(TransferHeaders.TOKEN, token)
            setBody(createRequest(sizeBytes = 10L, chunkSizeBytes = 4))
        }
        // Still AWAITING_ACCEPTANCE — never transitioned to TRANSFERRING.

        val response = client.put("/transfer/t1/chunk/0") {
            header(TransferHeaders.TOKEN, token)
            header(TransferHeaders.OFFSET, "0")
            header("Content-Length", "4")
            setBody(byteArrayOf(1, 2, 3, 4))
        }

        assertEquals(HttpStatusCode.Conflict, response.status)
        assertEquals("not_transferring", response.body<TransferErrorResponse>().reason)
    }

    @Test
    fun `chunk upload with an unknown token is rejected`() = testApplication {
        val sessionStore = PairingSessionStore(iterations = 10)
        val repository = FakeTransferRepository()
        application { installTransfer(sessionStore, repository, FakeStaging(tempFolder.root)) }
        val client = createClient { install(ClientContentNegotiation) { json() } }

        val response = client.put("/transfer/t1/chunk/0") {
            header(TransferHeaders.TOKEN, encode(ByteArray(32)))
            header(TransferHeaders.OFFSET, "0")
            header("Content-Length", "4")
            setBody(byteArrayOf(1, 2, 3, 4))
        }

        assertEquals(HttpStatusCode.Unauthorized, response.status)
    }

    @Test
    fun `progress query reports receiver committed state as the resume authority`() = testApplication {
        val sessionStore = PairingSessionStore(iterations = 10)
        val repository = FakeTransferRepository()
        application { installTransfer(sessionStore, repository, FakeStaging(tempFolder.root)) }
        val client = createClient { install(ClientContentNegotiation) { json() } }
        val token = pairedToken(sessionStore)

        client.post("/transfer/create") {
            contentType(ContentType.Application.Json)
            header(TransferHeaders.TOKEN, token)
            setBody(createRequest(sizeBytes = 10L, chunkSizeBytes = 4))
        }
        repository.transitionState("t1", TransferState.TRANSFERRING)
        client.put("/transfer/t1/chunk/0") {
            header(TransferHeaders.TOKEN, token)
            header(TransferHeaders.OFFSET, "0")
            header("Content-Length", "4")
            setBody(byteArrayOf(1, 2, 3, 4))
        }

        val response = client.get("/transfer/t1/progress") {
            header(TransferHeaders.TOKEN, token)
        }

        assertEquals(HttpStatusCode.OK, response.status)
        val body = response.body<TransferProgressResponse>()
        assertEquals(TransferState.TRANSFERRING.name, body.state)
        assertEquals(4L, body.committedBytes)
        assertEquals(1, body.nextExpectedIndex)
    }

    @Test
    fun `progress query for another peer's transfer is rejected`() = testApplication {
        val sessionStore = PairingSessionStore(iterations = 10)
        val repository = FakeTransferRepository()
        application { installTransfer(sessionStore, repository, FakeStaging(tempFolder.root)) }
        val client = createClient { install(ClientContentNegotiation) { json() } }
        val token = pairedToken(sessionStore, peerDeviceId = "peer-1")

        client.post("/transfer/create") {
            contentType(ContentType.Application.Json)
            header(TransferHeaders.TOKEN, token)
            setBody(createRequest())
        }

        // A second, unrelated peer pairs afterward (overwrites the single-slot PairingSessionStore,
        // same as today's real one-peer-at-a-time behavior) and tries to read peer-1's transfer.
        val otherToken = pairedToken(sessionStore, peerDeviceId = "peer-2")
        val response = client.get("/transfer/t1/progress") {
            header(TransferHeaders.TOKEN, otherToken)
        }

        assertEquals(HttpStatusCode.NotFound, response.status)
    }

    @Test
    fun `cancel moves a non-terminal transfer to cancelled and removes staging bytes`() = testApplication {
        val sessionStore = PairingSessionStore(iterations = 10)
        val repository = FakeTransferRepository()
        application { installTransfer(sessionStore, repository, FakeStaging(tempFolder.root)) }
        val client = createClient { install(ClientContentNegotiation) { json() } }
        val token = pairedToken(sessionStore)

        client.post("/transfer/create") {
            contentType(ContentType.Application.Json)
            header(TransferHeaders.TOKEN, token)
            setBody(createRequest(sizeBytes = 10L, chunkSizeBytes = 4))
        }
        repository.transitionState("t1", TransferState.TRANSFERRING)
        client.put("/transfer/t1/chunk/0") {
            header(TransferHeaders.TOKEN, token)
            header(TransferHeaders.OFFSET, "0")
            header("Content-Length", "4")
            setBody(byteArrayOf(1, 2, 3, 4))
        }

        val response = client.post("/transfer/t1/cancel") {
            header(TransferHeaders.TOKEN, token)
        }

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(TransferState.CANCELLED.name, response.body<TransferCancelResponse>().state)
        assertEquals(TransferState.CANCELLED, repository.find("t1")!!.state)
        assertFalse(File(tempFolder.root, "t1.part").exists())
    }

    @Test
    fun `cancelling an already terminal transfer is rejected`() = testApplication {
        val sessionStore = PairingSessionStore(iterations = 10)
        val repository = FakeTransferRepository()
        application { installTransfer(sessionStore, repository, FakeStaging(tempFolder.root)) }
        val client = createClient { install(ClientContentNegotiation) { json() } }
        val token = pairedToken(sessionStore)

        client.post("/transfer/create") {
            contentType(ContentType.Application.Json)
            header(TransferHeaders.TOKEN, token)
            setBody(createRequest())
        }
        client.post("/transfer/t1/cancel") { header(TransferHeaders.TOKEN, token) }

        val second = client.post("/transfer/t1/cancel") { header(TransferHeaders.TOKEN, token) }

        assertEquals(HttpStatusCode.Conflict, second.status)
    }
}
