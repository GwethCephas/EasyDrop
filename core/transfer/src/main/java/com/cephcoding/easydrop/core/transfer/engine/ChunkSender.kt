package com.cephcoding.easydrop.core.transfer.engine

import com.cephcoding.easydrop.core.transfer.crypto.TransferHashing
import com.cephcoding.easydrop.core.transfer.crypto.toHex
import com.cephcoding.easydrop.core.transfer.server.ChunkAckResponse
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.header
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode
import java.io.InputStream

sealed interface ChunkSendResult {
    data class Acknowledged(val localDigestHex: String, val ack: ChunkAckResponse) : ChunkSendResult
    data class Rejected(val status: HttpStatusCode) : ChunkSendResult
    data class TransportFailure(val cause: Throwable) : ChunkSendResult
}

/**
 * Reads exactly [length] bytes from [source] — already positioned by the caller (e.g. after
 * `inputStream.skip(offset)`) — into memory and sends them as the PUT body. [length] is always
 * at most one protocol chunk (`TransferTuning.chunkSizeBytes`, a few MiB by default), never the
 * whole file — the "never buffer a whole file" requirement is about the file, not one chunk.
 *
 * Streaming the body directly from the InputStream via `OutgoingContent.WriteChannelContent` was
 * tried first but its `writeTo()` never actually ran against Ktor's `MockEngine` in testing (the
 * digest came out as the empty-input hash every time) — with no reliable way to verify it against
 * the real CIO engine either without a live two-device round trip, reading one bounded chunk into
 * a ByteArray and sending it via the well-proven `ByteArrayContent` path (already exercised by
 * TransferRoutesTest's chunk-upload tests) is the safer choice for something this correctness-critical.
 */
class ChunkSender(private val httpClient: HttpClient) {

    suspend fun sendChunk(
        url: String,
        token: String,
        offset: Long,
        length: Long,
        source: InputStream
    ): ChunkSendResult {
        return try {
            val bytes = readExactly(source, length)
            val digestHex = TransferHashing.newDigest().digest(bytes).toHex()

            val response: HttpResponse = httpClient.put(url) {
                header("X-EasyDrop-Token", token)
                header("X-EasyDrop-Offset", offset.toString())
                setBody(bytes)
            }

            if (response.status != HttpStatusCode.OK) {
                return ChunkSendResult.Rejected(response.status)
            }
            ChunkSendResult.Acknowledged(digestHex, response.body())
        } catch (e: Exception) {
            ChunkSendResult.TransportFailure(e)
        }
    }

    private fun readExactly(source: InputStream, length: Long): ByteArray {
        val bytes = ByteArray(length.toInt())
        var offset = 0
        while (offset < bytes.size) {
            val read = source.read(bytes, offset, bytes.size - offset)
            if (read <= 0) error("Source ended after $offset of ${bytes.size} bytes")
            offset += read
        }
        return bytes
    }
}
