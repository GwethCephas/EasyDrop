package com.cephcoding.easydrop.core.transfer.engine

import com.cephcoding.easydrop.core.transfer.crypto.TransferHashing
import com.cephcoding.easydrop.core.transfer.crypto.toHex
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import java.io.ByteArrayInputStream
import java.io.IOException
import kotlin.random.Random
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")

class ChunkSenderTest {

    private fun clientWith(handler: (request: io.ktor.client.request.HttpRequestData) -> Pair<HttpStatusCode, String>): HttpClient {
        val engine = MockEngine { request ->
            val (status, body) = handler(request)
            respond(content = body, status = status, headers = jsonHeaders)
        }
        return HttpClient(engine) { install(ContentNegotiation) { json() } }
    }

    @Test
    fun `successful send reports the acknowledged result with a matching local digest`() = runTest {
        val payload = Random(seed = 1).nextBytes(4096)
        val expectedDigest = TransferHashing.newDigest().digest(payload).toHex()

        val client = clientWith {
            HttpStatusCode.OK to """{"index":0,"committedBytes":4096,"chunkSha256":"$expectedDigest"}"""
        }
        val sender = ChunkSender(client)

        val result = sender.sendChunk(
            url = "http://127.0.0.1:12345/transfer/t1/chunk/0",
            token = "token-123",
            offset = 0L,
            length = payload.size.toLong(),
            source = ByteArrayInputStream(payload)
        )

        assertTrue(result is ChunkSendResult.Acknowledged)
        result as ChunkSendResult.Acknowledged
        assertEquals(expectedDigest, result.localDigestHex)
        assertEquals(expectedDigest, result.ack.chunkSha256)
        assertEquals(4096L, result.ack.committedBytes)
    }

    @Test
    fun `request carries the token and offset headers`() = runTest {
        var capturedToken: String? = null
        var capturedOffset: String? = null
        val client = clientWith { request ->
            capturedToken = request.headers["X-EasyDrop-Token"]
            capturedOffset = request.headers["X-EasyDrop-Offset"]
            HttpStatusCode.OK to """{"index":2,"committedBytes":12,"chunkSha256":null}"""
        }
        val sender = ChunkSender(client)

        sender.sendChunk(
            url = "http://127.0.0.1:12345/transfer/t1/chunk/2",
            token = "secret-token",
            offset = 8L,
            length = 4L,
            source = ByteArrayInputStream(byteArrayOf(1, 2, 3, 4))
        )

        assertEquals("secret-token", capturedToken)
        assertEquals("8", capturedOffset)
    }

    @Test
    fun `non-200 response is reported as rejected, not treated as success`() = runTest {
        val engine = MockEngine { respondError(HttpStatusCode.Conflict) }
        val client = HttpClient(engine) { install(ContentNegotiation) { json() } }
        val sender = ChunkSender(client)

        val result = sender.sendChunk(
            url = "http://127.0.0.1:12345/transfer/t1/chunk/0",
            token = "token",
            offset = 0L,
            length = 4L,
            source = ByteArrayInputStream(byteArrayOf(1, 2, 3, 4))
        )

        assertTrue(result is ChunkSendResult.Rejected)
        assertEquals(HttpStatusCode.Conflict, (result as ChunkSendResult.Rejected).status)
    }

    @Test
    fun `a transport exception is reported, not thrown`() = runTest {
        val engine = MockEngine { throw IOException("connection reset") }
        val client = HttpClient(engine) { install(ContentNegotiation) { json() } }
        val sender = ChunkSender(client)

        val result = sender.sendChunk(
            url = "http://127.0.0.1:12345/transfer/t1/chunk/0",
            token = "token",
            offset = 0L,
            length = 4L,
            source = ByteArrayInputStream(byteArrayOf(1, 2, 3, 4))
        )

        assertTrue(result is ChunkSendResult.TransportFailure)
    }

    @Test
    fun `a chunk larger than the internal copy buffer is hashed completely`() = runTest {
        val payload = Random(seed = 2).nextBytes(300 * 1024) // well over the 64 KiB internal buffer
        val expectedDigest = TransferHashing.newDigest().digest(payload).toHex()
        val client = clientWith {
            HttpStatusCode.OK to """{"index":0,"committedBytes":${payload.size},"chunkSha256":"$expectedDigest"}"""
        }
        val sender = ChunkSender(client)

        val result = sender.sendChunk(
            url = "http://127.0.0.1:12345/transfer/t1/chunk/0",
            token = "token",
            offset = 0L,
            length = payload.size.toLong(),
            source = ByteArrayInputStream(payload)
        )

        assertTrue(result is ChunkSendResult.Acknowledged)
        assertEquals(expectedDigest, (result as ChunkSendResult.Acknowledged).localDigestHex)
    }
}
