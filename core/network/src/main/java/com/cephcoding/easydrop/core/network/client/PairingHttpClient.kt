package com.cephcoding.easydrop.core.network.client

import com.cephcoding.easydrop.core.network.model.ConnectionTarget
import com.cephcoding.easydrop.core.network.server.PairingErrorResponse
import com.cephcoding.easydrop.core.network.server.PairingInitiateRequest
import com.cephcoding.easydrop.core.network.server.PairingInitiateResponse
import com.cephcoding.easydrop.core.network.server.PairingVerifyRequest
import com.cephcoding.easydrop.core.network.server.PairingVerifyResponse
import com.cephcoding.easydrop.core.network.server.StatusResponse
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess

sealed interface StatusOutcome {
    data class Success(val response: StatusResponse) : StatusOutcome
    data class Failure(val message: String) : StatusOutcome
}

sealed interface InitiateClientOutcome {
    data class Success(val response: PairingInitiateResponse) : InitiateClientOutcome
    data object Busy : InitiateClientOutcome
    data class Failure(val message: String) : InitiateClientOutcome
}

sealed interface VerifyClientOutcome {
    data class Success(val response: PairingVerifyResponse) : VerifyClientOutcome
    data class Rejected(val reason: String, val remainingAttempts: Int?) : VerifyClientOutcome
    data class Failure(val message: String) : VerifyClientOutcome
}

class PairingHttpClient(
    private val httpClient: HttpClient
) {
    suspend fun fetchStatus(target: ConnectionTarget): StatusOutcome = runCatching {
        val response = httpClient.get(url(target, "/status"))
        if (response.status.isSuccess()) {
            StatusOutcome.Success(response.body())
        } else {
            StatusOutcome.Failure("Unexpected status: ${response.status.value}")
        }
    }.getOrElse { throwable -> StatusOutcome.Failure(throwable.message ?: "Unable to reach device") }

    suspend fun initiate(
        target: ConnectionTarget,
        initiatorDeviceId: String,
        initiatorDeviceName: String,
        clientNonce: String
    ): InitiateClientOutcome = runCatching {
        val response = httpClient.post(url(target, "/pairing/initiate")) {
            contentType(ContentType.Application.Json)
            setBody(PairingInitiateRequest(initiatorDeviceId, initiatorDeviceName, clientNonce))
        }
        when {
            response.status.isSuccess() -> InitiateClientOutcome.Success(response.body())
            response.status == HttpStatusCode.Conflict -> InitiateClientOutcome.Busy
            else -> InitiateClientOutcome.Failure(response.body<PairingErrorResponse>().reason)
        }
    }.getOrElse { throwable -> InitiateClientOutcome.Failure(throwable.message ?: "Unable to start pairing") }

    suspend fun verify(target: ConnectionTarget, sessionId: String, clientProof: String): VerifyClientOutcome = runCatching {
        val response = httpClient.post(url(target, "/pairing/verify")) {
            contentType(ContentType.Application.Json)
            setBody(PairingVerifyRequest(sessionId, clientProof))
        }
        if (response.status.isSuccess()) {
            VerifyClientOutcome.Success(response.body())
        } else {
            val error = response.body<PairingErrorResponse>()
            VerifyClientOutcome.Rejected(error.reason, error.remainingAttempts)
        }
    }.getOrElse { throwable -> VerifyClientOutcome.Failure(throwable.message ?: "Unable to verify pairing") }

    private fun url(target: ConnectionTarget, path: String): String = "http://${target.host}:${target.port}$path"
}
