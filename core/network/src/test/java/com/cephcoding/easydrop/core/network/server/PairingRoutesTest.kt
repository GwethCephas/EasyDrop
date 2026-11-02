package com.cephcoding.easydrop.core.network.server

import com.cephcoding.easydrop.core.network.crypto.PairingCrypto
import com.cephcoding.easydrop.core.network.pairing.PairingSessionStore
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation as ClientContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation as ServerContentNegotiation
import io.ktor.server.testing.testApplication
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Test

private fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
private fun decode(value: String): ByteArray = Base64.getDecoder().decode(value)

class PairingRoutesTest {

    private val deviceId = "device-1"
    private val deviceName = "Test Device"

    private fun Application.installPairing(sessionStore: PairingSessionStore) {
        install(ServerContentNegotiation) { json() }
        pairingRoutes(deviceId, deviceName, 1, sessionStore)
    }

    @Test
    fun `status returns device identity`() = testApplication {
        application { installPairing(PairingSessionStore(iterations = 10)) }
        val client = createClient { install(ClientContentNegotiation) { json() } }

        val body = client.get("/status").body<StatusResponse>()

        assertEquals(deviceId, body.deviceId)
        assertEquals(deviceName, body.deviceName)
        assertEquals(1, body.protocolVersion)
    }

    @Test
    fun `full initiate then verify succeeds with correct proof`() = testApplication {
        val sessionStore = PairingSessionStore(iterations = 10)
        application { installPairing(sessionStore) }
        val client = createClient { install(ClientContentNegotiation) { json() } }

        val clientNonce = PairingCrypto.generateNonce()
        val initiateResponse = client.post("/pairing/initiate") {
            contentType(ContentType.Application.Json)
            setBody(PairingInitiateRequest("client-1", "Client Device", encode(clientNonce)))
        }.body<PairingInitiateResponse>()

        val pin = sessionStore.currentPin.value!!
        val salt = decode(initiateResponse.salt)
        val serverNonce = decode(initiateResponse.serverNonce)
        val derivedKey = PairingCrypto.deriveKey(pin, salt, initiateResponse.iterations)
        val proof = PairingCrypto.clientProof(derivedKey, clientNonce, serverNonce, initiateResponse.sessionId)

        val verifyResponse = client.post("/pairing/verify") {
            contentType(ContentType.Application.Json)
            setBody(PairingVerifyRequest(initiateResponse.sessionId, encode(proof)))
        }
        val verifyBody = verifyResponse.body<PairingVerifyResponse>()

        assertEquals(HttpStatusCode.OK, verifyResponse.status)
        assertEquals(true, verifyBody.success)

        val expectedServerProof = PairingCrypto.serverProof(derivedKey, serverNonce, clientNonce, initiateResponse.sessionId)
        assertEquals(encode(expectedServerProof), verifyBody.serverProof)
    }

    @Test
    fun `wrong pin is rejected and locks out after repeated attempts`() = testApplication {
        val sessionStore = PairingSessionStore(iterations = 10, maxAttempts = 2)
        application { installPairing(sessionStore) }
        val client = createClient { install(ClientContentNegotiation) { json() } }

        val initiateResponse = client.post("/pairing/initiate") {
            contentType(ContentType.Application.Json)
            setBody(PairingInitiateRequest("client-1", "Client Device", encode(PairingCrypto.generateNonce())))
        }.body<PairingInitiateResponse>()

        val badProof = encode(ByteArray(32))

        val first = client.post("/pairing/verify") {
            contentType(ContentType.Application.Json)
            setBody(PairingVerifyRequest(initiateResponse.sessionId, badProof))
        }
        assertEquals(HttpStatusCode.Unauthorized, first.status)

        val second = client.post("/pairing/verify") {
            contentType(ContentType.Application.Json)
            setBody(PairingVerifyRequest(initiateResponse.sessionId, badProof))
        }
        assertEquals(HttpStatusCode.Unauthorized, second.status)
        assertEquals("locked_out", second.body<PairingErrorResponse>().reason)
    }

    @Test
    fun `expired session is rejected`() = testApplication {
        var time = 0L
        val sessionStore = PairingSessionStore(now = { time }, iterations = 10, ttlMillis = 100)
        application { installPairing(sessionStore) }
        val client = createClient { install(ClientContentNegotiation) { json() } }

        val initiateResponse = client.post("/pairing/initiate") {
            contentType(ContentType.Application.Json)
            setBody(PairingInitiateRequest("client-1", "Client Device", encode(PairingCrypto.generateNonce())))
        }.body<PairingInitiateResponse>()

        time = 101

        val response = client.post("/pairing/verify") {
            contentType(ContentType.Application.Json)
            setBody(PairingVerifyRequest(initiateResponse.sessionId, encode(ByteArray(32))))
        }
        assertEquals(HttpStatusCode.Gone, response.status)
    }

    @Test
    fun `concurrent initiate returns conflict`() = testApplication {
        val sessionStore = PairingSessionStore(iterations = 10)
        application { installPairing(sessionStore) }
        val client = createClient { install(ClientContentNegotiation) { json() } }

        client.post("/pairing/initiate") {
            contentType(ContentType.Application.Json)
            setBody(PairingInitiateRequest("client-1", "Client Device", encode(PairingCrypto.generateNonce())))
        }

        val second = client.post("/pairing/initiate") {
            contentType(ContentType.Application.Json)
            setBody(PairingInitiateRequest("client-2", "Client Device 2", encode(PairingCrypto.generateNonce())))
        }
        assertEquals(HttpStatusCode.Conflict, second.status)
    }
}
