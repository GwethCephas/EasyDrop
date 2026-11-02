package com.cephcoding.easydrop.core.network.connection

import com.cephcoding.easydrop.core.network.client.PairingHttpClient
import com.cephcoding.easydrop.core.network.crypto.PairingCrypto
import com.cephcoding.easydrop.core.network.model.ConnectionState
import com.cephcoding.easydrop.core.network.model.ConnectionTarget
import com.cephcoding.easydrop.core.network.server.PairingErrorResponse
import com.cephcoding.easydrop.core.network.server.PairingInitiateRequest
import com.cephcoding.easydrop.core.network.server.PairingInitiateResponse
import com.cephcoding.easydrop.core.network.server.PairingVerifyResponse
import com.cephcoding.easydrop.core.network.server.StatusResponse
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.http.content.OutgoingContent
import io.ktor.serialization.kotlinx.json.json
import java.util.Base64
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private val wireJson = Json { ignoreUnknownKeys = true }
private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")
private val target = ConnectionTarget(host = "192.168.1.5", port = 12345)

class InitiatorConnectionSessionTest {

    private fun sessionWith(handler: (path: String) -> Pair<HttpStatusCode, String>): InitiatorConnectionSession {
        val engine = MockEngine { request ->
            val (status, body) = handler(request.url.encodedPath)
            respond(content = body, status = status, headers = jsonHeaders)
        }
        val httpClient = HttpClient(engine) {
            install(ContentNegotiation) { json() }
        }
        return InitiatorConnectionSession(PairingHttpClient(httpClient))
    }

    @Test
    fun `unreachable status fails fast`() = runTest {
        val engine = MockEngine { respondError(HttpStatusCode.ServiceUnavailable) }
        val httpClient = HttpClient(engine) { install(ContentNegotiation) { json() } }
        val session = InitiatorConnectionSession(PairingHttpClient(httpClient))

        session.begin(target, "local-id", "Local Device")

        assertTrue(session.state.value is ConnectionState.Failed)
    }

    @Test
    fun `busy initiate response fails the session`() = runTest {
        val session = sessionWith { path ->
            when (path) {
                "/status" -> HttpStatusCode.OK to wireJson.encodeToString(StatusResponse("peer-id", "Peer Device", 1))
                "/pairing/initiate" -> HttpStatusCode.Conflict to wireJson.encodeToString(PairingErrorResponse("busy"))
                else -> HttpStatusCode.NotFound to "{}"
            }
        }

        session.begin(target, "local-id", "Local Device")

        val state = session.state.value
        assertTrue(state is ConnectionState.Failed)
    }

    @Test
    fun `happy path reaches Connected with a matching server proof`() = runTest {
        // Stateful handler (not the path-only `sessionWith` helper): the verify branch needs the
        // clientNonce captured from the initiate request body to compute a correct server proof.
        var pin = ""
        var salt = ByteArray(0)
        var serverNonce = ByteArray(0)
        var sessionIdValue = ""
        var clientNonce = ByteArray(0)

        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/status" -> respond(
                    content = wireJson.encodeToString(StatusResponse("peer-id", "Peer Device", 1)),
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders
                )
                "/pairing/initiate" -> {
                    val requestBody = String((request.body as OutgoingContent.ByteArrayContent).bytes())
                    val parsed = wireJson.decodeFromString<PairingInitiateRequest>(requestBody)
                    clientNonce = Base64.getDecoder().decode(parsed.clientNonce)
                    pin = PairingCrypto.generatePin()
                    salt = PairingCrypto.generateSalt()
                    serverNonce = PairingCrypto.generateNonce()
                    sessionIdValue = "session-xyz"
                    respond(
                        content = wireJson.encodeToString(
                            PairingInitiateResponse(
                                sessionId = sessionIdValue,
                                salt = Base64.getEncoder().encodeToString(salt),
                                serverNonce = Base64.getEncoder().encodeToString(serverNonce),
                                iterations = 10,
                                expiresAtEpochMillis = Long.MAX_VALUE
                            )
                        ),
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders
                    )
                }
                "/pairing/verify" -> {
                    val derivedKey = PairingCrypto.deriveKey(pin, salt, 10)
                    val serverProof = PairingCrypto.serverProof(derivedKey, serverNonce, clientNonce, sessionIdValue)
                    respond(
                        content = wireJson.encodeToString(
                            PairingVerifyResponse(
                                success = true,
                                serverProof = Base64.getEncoder().encodeToString(serverProof),
                                sessionToken = Base64.getEncoder().encodeToString(PairingCrypto.generateToken()),
                                expiresAtEpochMillis = Long.MAX_VALUE
                            )
                        ),
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders
                    )
                }
                else -> respond(content = "{}", status = HttpStatusCode.NotFound, headers = jsonHeaders)
            }
        }
        val httpClient = HttpClient(engine) { install(ContentNegotiation) { json() } }
        val session = InitiatorConnectionSession(PairingHttpClient(httpClient))

        session.begin(target, "local-id", "Local Device")
        assertTrue(session.state.value is ConnectionState.AwaitingPairing)

        session.submitPin(pin)
        assertTrue(session.state.value is ConnectionState.Connected)
    }

    @Test
    fun `wrong pin verify response fails the session`() = runTest {
        val session = sessionWith { path ->
            when (path) {
                "/status" -> HttpStatusCode.OK to wireJson.encodeToString(StatusResponse("peer-id", "Peer Device", 1))
                "/pairing/initiate" -> HttpStatusCode.OK to wireJson.encodeToString(
                    PairingInitiateResponse(
                        sessionId = "session-xyz",
                        salt = Base64.getEncoder().encodeToString(PairingCrypto.generateSalt()),
                        serverNonce = Base64.getEncoder().encodeToString(PairingCrypto.generateNonce()),
                        iterations = 10,
                        expiresAtEpochMillis = Long.MAX_VALUE
                    )
                )
                "/pairing/verify" -> HttpStatusCode.Unauthorized to
                    wireJson.encodeToString(PairingErrorResponse("wrong_proof", remainingAttempts = 2))
                else -> HttpStatusCode.NotFound to "{}"
            }
        }

        session.begin(target, "local-id", "Local Device")
        session.submitPin("000000")

        val state = session.state.value
        assertTrue(state is ConnectionState.Failed)
        assertTrue((state as ConnectionState.Failed).message.contains("Incorrect PIN"))
    }

    @Test
    fun `expired verify response fails the session`() = runTest {
        val session = sessionWith { path ->
            when (path) {
                "/status" -> HttpStatusCode.OK to wireJson.encodeToString(StatusResponse("peer-id", "Peer Device", 1))
                "/pairing/initiate" -> HttpStatusCode.OK to wireJson.encodeToString(
                    PairingInitiateResponse(
                        sessionId = "session-xyz",
                        salt = Base64.getEncoder().encodeToString(PairingCrypto.generateSalt()),
                        serverNonce = Base64.getEncoder().encodeToString(PairingCrypto.generateNonce()),
                        iterations = 10,
                        expiresAtEpochMillis = Long.MAX_VALUE
                    )
                )
                "/pairing/verify" -> HttpStatusCode.Gone to wireJson.encodeToString(PairingErrorResponse("expired"))
                else -> HttpStatusCode.NotFound to "{}"
            }
        }

        session.begin(target, "local-id", "Local Device")
        session.submitPin("000000")

        assertTrue(session.state.value is ConnectionState.Failed)
    }

    @Test
    fun `mismatched server proof fails even though verify reported success`() = runTest {
        val session = sessionWith { path ->
            when (path) {
                "/status" -> HttpStatusCode.OK to wireJson.encodeToString(StatusResponse("peer-id", "Peer Device", 1))
                "/pairing/initiate" -> HttpStatusCode.OK to wireJson.encodeToString(
                    PairingInitiateResponse(
                        sessionId = "session-xyz",
                        salt = Base64.getEncoder().encodeToString(PairingCrypto.generateSalt()),
                        serverNonce = Base64.getEncoder().encodeToString(PairingCrypto.generateNonce()),
                        iterations = 10,
                        expiresAtEpochMillis = Long.MAX_VALUE
                    )
                )
                "/pairing/verify" -> HttpStatusCode.OK to wireJson.encodeToString(
                    PairingVerifyResponse(
                        success = true,
                        serverProof = Base64.getEncoder().encodeToString(ByteArray(32)),
                        sessionToken = Base64.getEncoder().encodeToString(PairingCrypto.generateToken()),
                        expiresAtEpochMillis = Long.MAX_VALUE
                    )
                )
                else -> HttpStatusCode.NotFound to "{}"
            }
        }

        session.begin(target, "local-id", "Local Device")
        session.submitPin("000000")

        val state = session.state.value
        assertTrue(state is ConnectionState.Failed)
        assertEquals("Could not verify the receiving device's identity", (state as ConnectionState.Failed).message)
    }
}
