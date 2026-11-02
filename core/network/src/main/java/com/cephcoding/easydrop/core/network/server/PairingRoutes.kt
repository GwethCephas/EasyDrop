package com.cephcoding.easydrop.core.network.server

import com.cephcoding.easydrop.core.network.pairing.InitiateOutcome
import com.cephcoding.easydrop.core.network.pairing.PairingSessionStore
import com.cephcoding.easydrop.core.network.pairing.VerifyOutcome
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.call
import io.ktor.server.plugins.origin
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import java.util.Base64

fun Application.pairingRoutes(
    deviceId: String,
    deviceName: String,
    protocolVersion: Int,
    sessionStore: PairingSessionStore
) {
    val encoder = Base64.getEncoder()
    val decoder = Base64.getDecoder()

    routing {
        get("/status") {
            call.respond(StatusResponse(deviceId, deviceName, protocolVersion))
        }

        post("/pairing/initiate") {
            val request = call.receive<PairingInitiateRequest>()
            val remoteAddress = call.request.origin.remoteHost
            val clientNonce = decoder.decode(request.clientNonce)

            when (
                val outcome = sessionStore.initiate(
                    remoteAddress = remoteAddress,
                    clientNonce = clientNonce,
                    initiatorDeviceId = request.initiatorDeviceId,
                    initiatorDeviceName = request.initiatorDeviceName
                )
            ) {
                is InitiateOutcome.Created -> call.respond(
                    PairingInitiateResponse(
                        sessionId = outcome.sessionId,
                        salt = encoder.encodeToString(outcome.salt),
                        serverNonce = encoder.encodeToString(outcome.serverNonce),
                        iterations = outcome.iterations,
                        expiresAtEpochMillis = outcome.expiresAtEpochMillis
                    )
                )

                InitiateOutcome.Busy -> call.respond(HttpStatusCode.Conflict, PairingErrorResponse(reason = "busy"))
            }
        }

        post("/pairing/verify") {
            val request = call.receive<PairingVerifyRequest>()
            val remoteAddress = call.request.origin.remoteHost
            val clientProof = decoder.decode(request.clientProof)

            when (val outcome = sessionStore.verify(remoteAddress, request.sessionId, clientProof)) {
                is VerifyOutcome.Success -> call.respond(
                    PairingVerifyResponse(
                        success = true,
                        serverProof = encoder.encodeToString(outcome.serverProof),
                        sessionToken = encoder.encodeToString(outcome.sessionToken),
                        expiresAtEpochMillis = outcome.expiresAtEpochMillis
                    )
                )

                is VerifyOutcome.WrongProof -> call.respond(
                    HttpStatusCode.Unauthorized,
                    PairingErrorResponse(reason = "wrong_proof", remainingAttempts = outcome.remainingAttempts)
                )

                VerifyOutcome.Expired -> call.respond(HttpStatusCode.Gone, PairingErrorResponse(reason = "expired"))
                VerifyOutcome.NotFound -> call.respond(HttpStatusCode.NotFound, PairingErrorResponse(reason = "not_found"))
                VerifyOutcome.ForbiddenPeer -> call.respond(HttpStatusCode.Forbidden, PairingErrorResponse(reason = "forbidden_peer"))
                VerifyOutcome.LockedOut -> call.respond(HttpStatusCode.Unauthorized, PairingErrorResponse(reason = "locked_out"))
            }
        }
    }
}
