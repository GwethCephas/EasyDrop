package com.cephcoding.easydrop.core.transfer.client

import com.cephcoding.easydrop.core.network.model.ConnectionTarget
import com.cephcoding.easydrop.core.transfer.server.TransferCancelResponse
import com.cephcoding.easydrop.core.transfer.server.TransferCreateRequest
import com.cephcoding.easydrop.core.transfer.server.TransferCreateResponse
import com.cephcoding.easydrop.core.transfer.server.TransferErrorResponse
import com.cephcoding.easydrop.core.transfer.server.TransferHeaders
import com.cephcoding.easydrop.core.transfer.server.TransferProgressResponse
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess

sealed interface TransferCreateOutcome {
    data class Success(val response: TransferCreateResponse) : TransferCreateOutcome
    data class Rejected(val reason: String) : TransferCreateOutcome
    data class Failure(val message: String) : TransferCreateOutcome
}

sealed interface TransferProgressOutcome {
    data class Success(val response: TransferProgressResponse) : TransferProgressOutcome
    data class Failure(val message: String) : TransferProgressOutcome
}

sealed interface TransferCancelOutcome {
    data class Success(val response: TransferCancelResponse) : TransferCancelOutcome
    data class Failure(val message: String) : TransferCancelOutcome
}

/** Create/progress/cancel — the typed JSON corners of the protocol. Chunk upload is [com.cephcoding.easydrop.core.transfer.engine.ChunkSender]'s job: raw streamed bytes, not a JSON body. */
class TransferHttpClient(
    private val httpClient: HttpClient
) {
    suspend fun create(target: ConnectionTarget, token: String, request: TransferCreateRequest): TransferCreateOutcome =
        runCatching {
            val response = httpClient.post(url(target, "/transfer/create")) {
                contentType(ContentType.Application.Json)
                header(TransferHeaders.TOKEN, token)
                setBody(request)
            }
            if (response.status.isSuccess()) {
                TransferCreateOutcome.Success(response.body())
            } else {
                TransferCreateOutcome.Rejected(response.body<TransferErrorResponse>().reason)
            }
        }.getOrElse { throwable -> TransferCreateOutcome.Failure(throwable.message ?: "Unable to create transfer") }

    suspend fun progress(target: ConnectionTarget, token: String, transferId: String): TransferProgressOutcome =
        runCatching {
            val response = httpClient.get(url(target, "/transfer/$transferId/progress")) {
                header(TransferHeaders.TOKEN, token)
            }
            if (response.status.isSuccess()) {
                TransferProgressOutcome.Success(response.body())
            } else {
                TransferProgressOutcome.Failure("Unexpected status: ${response.status.value}")
            }
        }.getOrElse { throwable -> TransferProgressOutcome.Failure(throwable.message ?: "Unable to query progress") }

    suspend fun cancel(target: ConnectionTarget, token: String, transferId: String): TransferCancelOutcome =
        runCatching {
            val response = httpClient.post(url(target, "/transfer/$transferId/cancel")) {
                header(TransferHeaders.TOKEN, token)
            }
            if (response.status.isSuccess()) {
                TransferCancelOutcome.Success(response.body())
            } else {
                TransferCancelOutcome.Failure("Unexpected status: ${response.status.value}")
            }
        }.getOrElse { throwable -> TransferCancelOutcome.Failure(throwable.message ?: "Unable to cancel transfer") }

    fun chunkUrl(target: ConnectionTarget, transferId: String, index: Int): String =
        url(target, "/transfer/$transferId/chunk/$index")

    private fun url(target: ConnectionTarget, path: String): String = "http://${target.host}:${target.port}$path"
}
