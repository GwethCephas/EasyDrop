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
import com.cephcoding.easydrop.core.transfer.data.TransferRepository
import com.cephcoding.easydrop.core.transfer.engine.PeerSessionRegistry
import com.cephcoding.easydrop.core.transfer.model.PeerBinding
import com.cephcoding.easydrop.core.transfer.model.PeerSession
import com.cephcoding.easydrop.core.transfer.model.Transfer
import com.cephcoding.easydrop.core.transfer.model.TransferState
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

    /** Hand-written fake — only the peer-session methods PeerSessionRegistry actually calls are meaningful. */
    private class FakeTransferRepositoryForPeerSessions : TransferRepository {
        val upsertedPeerSessions = mutableListOf<PeerSession>()

        override fun observeActive() = error("Not used in this test")
        override fun observeAll() = error("Not used in this test")
        override suspend fun find(transferId: String): Transfer? = error("Not used in this test")
        override suspend fun insert(transfer: Transfer) = error("Not used in this test")
        override suspend fun commitChunk(transferId: String, committedBytes: Long, committedChunkCount: Int) = error("Not used in this test")
        override suspend fun transitionState(transferId: String, next: TransferState, failureReason: String?) = error("Not used in this test")
        override suspend fun updateDestinationUri(transferId: String, destinationUri: String) = error("Not used in this test")
        override suspend fun forceProgress(transferId: String, committedBytes: Long, committedChunkCount: Int) = error("Not used in this test")
        override suspend fun upsertPeerBinding(binding: PeerBinding) = error("Not used in this test")
        override suspend fun findPeerBinding(peerDeviceId: String): PeerBinding? = error("Not used in this test")
        override suspend fun findPeerBindingByTokenHash(tokenHash: String): PeerBinding? = error("Not used in this test")

        override suspend fun upsertPeerSession(session: PeerSession) {
            upsertedPeerSessions += session
        }
        override suspend fun findPeerSession(sessionId: String): PeerSession? =
            upsertedPeerSessions.find { it.sessionId == sessionId }
        override suspend fun findLatestPeerSessionForDevice(peerDeviceId: String): PeerSession? =
            upsertedPeerSessions.filter { it.peerDeviceId == peerDeviceId }.maxByOrNull { it.establishedAt }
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
        val viewModel = PairingViewModel(session, preferencesRepository(), PeerSessionRegistry(FakeTransferRepositoryForPeerSessions()))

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
        val repository = FakeTransferRepositoryForPeerSessions()
        val viewModel = PairingViewModel(session, preferencesRepository(), PeerSessionRegistry(repository))

        viewModel.connect("192.168.1.5", 12345, "Peer Device")

        viewModel.uiState.test {
            assertEquals(PairingUiState.Connecting, awaitItem())
            val awaitingPin = awaitItem()
            assertTrue(awaitingPin is PairingUiState.AwaitingPin)

            viewModel.submitPin(pin)

            assertEquals(PairingUiState.Authenticating, awaitItem())
            val connected = awaitItem()
            assertTrue(connected is PairingUiState.Connected)
            connected as PairingUiState.Connected
            assertEquals("Peer Device", connected.remoteDeviceName)
            assertEquals(sessionId, connected.sessionId)
        }

        // The handoff this exists for: a transfer feature must be able to look the session back
        // up by the opaque sessionId that's all that's allowed to cross the nav boundary.
        assertEquals(1, repository.upsertedPeerSessions.size)
        assertEquals(sessionId, repository.upsertedPeerSessions.single().sessionId)
        assertEquals("192.168.1.5", repository.upsertedPeerSessions.single().host)
    }
}
