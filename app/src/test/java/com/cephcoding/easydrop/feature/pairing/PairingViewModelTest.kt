package com.cephcoding.easydrop.feature.pairing

import app.cash.turbine.test
import com.cephcoding.easydrop.core.datastore.UserPreferences
import com.cephcoding.easydrop.core.datastore.UserPreferencesRepository
import com.cephcoding.easydrop.core.network.client.PairingHttpClient
import com.cephcoding.easydrop.core.network.connection.InitiatorConnectionSession
import com.cephcoding.easydrop.core.network.crypto.PairingCrypto
import com.cephcoding.easydrop.core.network.server.PairingErrorResponse
import com.cephcoding.easydrop.core.network.server.PairingInitiateRequest
import com.cephcoding.easydrop.core.network.server.PairingInitiateResponse
import com.cephcoding.easydrop.core.network.server.PairingVerifyResponse
import com.cephcoding.easydrop.core.network.server.StatusResponse
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private val wireJson = Json { ignoreUnknownKeys = true }
private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")

@OptIn(ExperimentalCoroutinesApi::class)
class PairingViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun preferencesRepository() = object : UserPreferencesRepository {
        override val userPreferences = flowOf(UserPreferences(deviceId = "local-id", deviceDisplayName = "Local Device"))
        override suspend fun setDeviceDisplayName(name: String) = error("Not used in this test")
    }

    @Test
    fun `busy response surfaces a Failed state`() = runTest {
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/status" -> respond(
                    content = wireJson.encodeToString(StatusResponse("peer-id", "Peer Device", 1)),
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders
                )
                "/pairing/initiate" -> respond(
                    content = wireJson.encodeToString(PairingErrorResponse("busy")),
                    status = HttpStatusCode.Conflict,
                    headers = jsonHeaders
                )
                else -> respond(content = "{}", status = HttpStatusCode.NotFound, headers = jsonHeaders)
            }
        }
        val session = InitiatorConnectionSession(
            PairingHttpClient(HttpClient(engine) { install(ContentNegotiation) { json() } })
        )
        val viewModel = PairingViewModel(session, preferencesRepository())

        viewModel.connect("192.168.1.5", 12345, "Peer Device")

        viewModel.uiState.test {
            assertEquals(PairingUiState.Connecting, awaitItem())
            val failed = awaitItem()
            assertTrue(failed is PairingUiState.Failed)
        }
    }

    @Test
    fun `successful pairing reaches Connected with the resolved peer name`() = runTest {
        var pin = ""
        var salt = ByteArray(0)
        var serverNonce = ByteArray(0)
        var clientNonce = ByteArray(0)
        val sessionId = "session-xyz"

        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/status" -> respond(
                    content = wireJson.encodeToString(StatusResponse("peer-id", "Peer Device", 1)),
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders
                )
                "/pairing/initiate" -> {
                    val body = String((request.body as OutgoingContent.ByteArrayContent).bytes())
                    clientNonce = Base64.getDecoder().decode(wireJson.decodeFromString<PairingInitiateRequest>(body).clientNonce)
                    pin = PairingCrypto.generatePin()
                    salt = PairingCrypto.generateSalt()
                    serverNonce = PairingCrypto.generateNonce()
                    respond(
                        content = wireJson.encodeToString(
                            PairingInitiateResponse(
                                sessionId = sessionId,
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
                    val serverProof = PairingCrypto.serverProof(derivedKey, serverNonce, clientNonce, sessionId)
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
        val session = InitiatorConnectionSession(
            PairingHttpClient(HttpClient(engine) { install(ContentNegotiation) { json() } })
        )
        val viewModel = PairingViewModel(session, preferencesRepository())

        viewModel.connect("192.168.1.5", 12345, "Peer Device")

        viewModel.uiState.test {
            assertEquals(PairingUiState.Connecting, awaitItem())
            val awaitingPin = awaitItem()
            assertTrue(awaitingPin is PairingUiState.AwaitingPin)

            viewModel.submitPin(pin)

            assertEquals(PairingUiState.Authenticating, awaitItem())
            val connected = awaitItem()
            assertTrue(connected is PairingUiState.Connected)
            assertEquals("Peer Device", (connected as PairingUiState.Connected).remoteDeviceName)
        }
    }
}
