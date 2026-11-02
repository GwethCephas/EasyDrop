package com.cephcoding.easydrop.core.network.connection

import com.cephcoding.easydrop.core.network.client.InitiateClientOutcome
import com.cephcoding.easydrop.core.network.client.PairingHttpClient
import com.cephcoding.easydrop.core.network.client.StatusOutcome
import com.cephcoding.easydrop.core.network.client.VerifyClientOutcome
import com.cephcoding.easydrop.core.network.crypto.PairingCrypto
import com.cephcoding.easydrop.core.network.model.ConnectionState
import com.cephcoding.easydrop.core.network.model.ConnectionTarget
import com.cephcoding.easydrop.core.network.model.PairedSession
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

// No internal CoroutineScope: begin()/submitPin() are suspend so the caller's scope owns cancellation.
class InitiatorConnectionSession(
    private val pairingHttpClient: PairingHttpClient
) {
    private val mutableState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val state: StateFlow<ConnectionState> = mutableState.asStateFlow()

    private var target: ConnectionTarget? = null
    private var localDeviceId: String = ""
    private var localDeviceName: String = ""
    private var resolvedPeerId: String? = null
    private var resolvedPeerName: String? = null
    private var sessionId: String? = null
    private var salt: ByteArray? = null
    private var serverNonce: ByteArray? = null
    private var clientNonce: ByteArray? = null
    private var iterations: Int = 0

    suspend fun begin(connectionTarget: ConnectionTarget, deviceId: String, deviceName: String) {
        target = connectionTarget
        localDeviceId = deviceId
        localDeviceName = deviceName
        mutableState.value = ConnectionState.Connecting(connectionTarget)

        when (val status = pairingHttpClient.fetchStatus(connectionTarget)) {
            is StatusOutcome.Success -> {
                resolvedPeerId = status.response.deviceId
                resolvedPeerName = status.response.deviceName
                startPairing(connectionTarget)
            }
            is StatusOutcome.Failure -> mutableState.value = ConnectionState.Failed(status.message)
        }
    }

    private suspend fun startPairing(connectionTarget: ConnectionTarget) {
        val nonce = PairingCrypto.generateNonce()
        clientNonce = nonce
        val outcome = pairingHttpClient.initiate(
            target = connectionTarget,
            initiatorDeviceId = localDeviceId,
            initiatorDeviceName = localDeviceName,
            clientNonce = Base64.getEncoder().encodeToString(nonce)
        )
        when (outcome) {
            is InitiateClientOutcome.Success -> {
                sessionId = outcome.response.sessionId
                salt = Base64.getDecoder().decode(outcome.response.salt)
                serverNonce = Base64.getDecoder().decode(outcome.response.serverNonce)
                iterations = outcome.response.iterations
                mutableState.value = ConnectionState.AwaitingPairing(outcome.response.sessionId)
            }

            InitiateClientOutcome.Busy ->
                mutableState.value = ConnectionState.Failed("Receiving device is busy pairing with someone else")

            is InitiateClientOutcome.Failure -> mutableState.value = ConnectionState.Failed(outcome.message)
        }
    }

    suspend fun submitPin(pin: String) {
        val connectionTarget = target ?: return
        val currentSessionId = sessionId ?: return
        val currentSalt = salt ?: return
        val currentServerNonce = serverNonce ?: return
        val currentClientNonce = clientNonce ?: return

        mutableState.value = ConnectionState.Authenticating(currentSessionId)

        val derivedKey = withContext(Dispatchers.Default) {
            PairingCrypto.deriveKey(pin, currentSalt, iterations)
        }
        val proof = PairingCrypto.clientProof(derivedKey, currentClientNonce, currentServerNonce, currentSessionId)
        val outcome = pairingHttpClient.verify(
            target = connectionTarget,
            sessionId = currentSessionId,
            clientProof = Base64.getEncoder().encodeToString(proof)
        )
        when (outcome) {
            is VerifyClientOutcome.Success ->
                handleVerifySuccess(outcome, derivedKey, currentServerNonce, currentClientNonce, currentSessionId)
            is VerifyClientOutcome.Rejected ->
                mutableState.value = ConnectionState.Failed(describeRejection(outcome.reason, outcome.remainingAttempts))
            is VerifyClientOutcome.Failure -> mutableState.value = ConnectionState.Failed(outcome.message)
        }
    }

    private fun handleVerifySuccess(
        outcome: VerifyClientOutcome.Success,
        derivedKey: ByteArray,
        currentServerNonce: ByteArray,
        currentClientNonce: ByteArray,
        currentSessionId: String
    ) {
        val expectedServerProof = PairingCrypto.serverProof(derivedKey, currentServerNonce, currentClientNonce, currentSessionId)
        val actualServerProof = Base64.getDecoder().decode(outcome.response.serverProof)
        if (!PairingCrypto.constantTimeEquals(expectedServerProof, actualServerProof)) {
            mutableState.value = ConnectionState.Failed("Could not verify the receiving device's identity")
            return
        }
        mutableState.value = ConnectionState.Connected(
            PairedSession(
                sessionId = currentSessionId,
                token = outcome.response.sessionToken,
                peerDeviceId = resolvedPeerId.orEmpty(),
                peerDeviceName = resolvedPeerName.orEmpty(),
                establishedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun retry() {
        val connectionTarget = target ?: return
        sessionId = null
        salt = null
        serverNonce = null
        clientNonce = null
        begin(connectionTarget, localDeviceId, localDeviceName)
    }

    fun cancel() {
        mutableState.value = ConnectionState.Disconnected
    }

    private fun describeRejection(reason: String, remainingAttempts: Int?): String = when (reason) {
        "wrong_proof" -> if (remainingAttempts != null && remainingAttempts > 0) {
            "Incorrect PIN, $remainingAttempts attempt(s) left"
        } else {
            "Incorrect PIN"
        }
        "locked_out" -> "Too many incorrect attempts, ask the receiving device to try again"
        "expired" -> "Pairing session expired, try again"
        "forbidden_peer" -> "Pairing session does not belong to this device"
        else -> "Pairing was rejected"
    }
}
