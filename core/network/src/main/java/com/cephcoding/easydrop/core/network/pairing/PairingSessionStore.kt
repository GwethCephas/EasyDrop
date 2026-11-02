package com.cephcoding.easydrop.core.network.pairing

import com.cephcoding.easydrop.core.network.crypto.PairingCrypto
import com.cephcoding.easydrop.core.network.model.PairedSession
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface InitiateOutcome {
    data class Created(
        val sessionId: String,
        val salt: ByteArray,
        val serverNonce: ByteArray,
        val iterations: Int,
        val expiresAtEpochMillis: Long
    ) : InitiateOutcome

    data object Busy : InitiateOutcome
}

sealed interface VerifyOutcome {
    data class Success(
        val serverProof: ByteArray,
        val sessionToken: ByteArray,
        val expiresAtEpochMillis: Long
    ) : VerifyOutcome

    data class WrongProof(val remainingAttempts: Int) : VerifyOutcome
    data object Expired : VerifyOutcome
    data object NotFound : VerifyOutcome
    data object ForbiddenPeer : VerifyOutcome
    data object LockedOut : VerifyOutcome
}

class PairingSessionStore(
    private val now: () -> Long = System::currentTimeMillis,
    private val iterations: Int = 20_000,
    private val maxAttempts: Int = 5,
    private val ttlMillis: Long = 120_000L
) {
    private class ActiveSession(
        val sessionId: String,
        val pin: String,
        val serverNonce: ByteArray,
        val clientNonce: ByteArray,
        val derivedKey: ByteArray,
        val remoteAddress: String,
        val initiatorDeviceId: String,
        val initiatorDeviceName: String,
        val expiresAtEpochMillis: Long,
        var attemptsRemaining: Int
    )

    private val mutex = Mutex()
    private var active: ActiveSession? = null

    private val mutableCurrentPin = MutableStateFlow<String?>(null)
    val currentPin: StateFlow<String?> = mutableCurrentPin.asStateFlow()

    private val mutablePairedSession = MutableStateFlow<PairedSession?>(null)
    val pairedSession: StateFlow<PairedSession?> = mutablePairedSession.asStateFlow()

    suspend fun initiate(
        remoteAddress: String,
        clientNonce: ByteArray,
        initiatorDeviceId: String,
        initiatorDeviceName: String
    ): InitiateOutcome = mutex.withLock {
        val currentTime = now()
        val existing = active
        if (existing != null && currentTime < existing.expiresAtEpochMillis) {
            return@withLock InitiateOutcome.Busy
        }

        val sessionId = UUID.randomUUID().toString()
        val pin = PairingCrypto.generatePin()
        val salt = PairingCrypto.generateSalt()
        val serverNonce = PairingCrypto.generateNonce()
        val derivedKey = PairingCrypto.deriveKey(pin, salt, iterations)
        val expiresAt = currentTime + ttlMillis

        active = ActiveSession(
            sessionId = sessionId,
            pin = pin,
            serverNonce = serverNonce,
            clientNonce = clientNonce,
            derivedKey = derivedKey,
            remoteAddress = remoteAddress,
            initiatorDeviceId = initiatorDeviceId,
            initiatorDeviceName = initiatorDeviceName,
            expiresAtEpochMillis = expiresAt,
            attemptsRemaining = maxAttempts
        )
        mutableCurrentPin.value = pin

        InitiateOutcome.Created(
            sessionId = sessionId,
            salt = salt,
            serverNonce = serverNonce,
            iterations = iterations,
            expiresAtEpochMillis = expiresAt
        )
    }

    suspend fun verify(remoteAddress: String, sessionId: String, clientProof: ByteArray): VerifyOutcome = mutex.withLock {
        val session = active ?: return@withLock VerifyOutcome.NotFound
        if (session.sessionId != sessionId) return@withLock VerifyOutcome.NotFound

        val currentTime = now()
        if (currentTime >= session.expiresAtEpochMillis) {
            clearActiveSession()
            return@withLock VerifyOutcome.Expired
        }
        if (session.remoteAddress != remoteAddress) return@withLock VerifyOutcome.ForbiddenPeer

        val expectedProof = PairingCrypto.clientProof(
            derivedKey = session.derivedKey,
            clientNonce = session.clientNonce,
            serverNonce = session.serverNonce,
            sessionId = sessionId
        )
        if (!PairingCrypto.constantTimeEquals(expectedProof, clientProof)) {
            session.attemptsRemaining -= 1
            return@withLock if (session.attemptsRemaining <= 0) {
                clearActiveSession()
                VerifyOutcome.LockedOut
            } else {
                VerifyOutcome.WrongProof(session.attemptsRemaining)
            }
        }

        val serverProof = PairingCrypto.serverProof(
            derivedKey = session.derivedKey,
            serverNonce = session.serverNonce,
            clientNonce = session.clientNonce,
            sessionId = sessionId
        )
        val token = PairingCrypto.generateToken()
        val expiresAt = session.expiresAtEpochMillis

        mutablePairedSession.value = PairedSession(
            sessionId = sessionId,
            token = Base64.getEncoder().encodeToString(token),
            peerDeviceId = session.initiatorDeviceId,
            peerDeviceName = session.initiatorDeviceName,
            establishedAt = currentTime
        )
        clearActiveSession()

        VerifyOutcome.Success(serverProof = serverProof, sessionToken = token, expiresAtEpochMillis = expiresAt)
    }

    /** Clears the in-progress pairing attempt and PIN; does not touch [pairedSession], which survives until [reset]. */
    private fun clearActiveSession() {
        active = null
        mutableCurrentPin.value = null
    }

    suspend fun reset() = mutex.withLock {
        clearActiveSession()
        mutablePairedSession.value = null
    }
}
