package com.cephcoding.easydrop.core.network.pairing

import com.cephcoding.easydrop.core.network.crypto.PairingCrypto
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val REMOTE_ADDRESS = "192.168.1.50"
private const val ITERATIONS = 10
private const val MAX_ATTEMPTS = 3
private const val TTL_MILLIS = 1_000L

class PairingSessionStoreTest {

    private fun newStore(clock: () -> Long) = PairingSessionStore(
        now = clock,
        iterations = ITERATIONS,
        maxAttempts = MAX_ATTEMPTS,
        ttlMillis = TTL_MILLIS
    )

    private suspend fun proofFor(store: PairingSessionStore, created: InitiateOutcome.Created, pin: String, clientNonce: ByteArray): ByteArray {
        val derivedKey = PairingCrypto.deriveKey(pin, created.salt, created.iterations)
        return PairingCrypto.clientProof(derivedKey, clientNonce, created.serverNonce, created.sessionId)
    }

    private suspend fun PairingSessionStore.initiate(remoteAddress: String, clientNonce: ByteArray): InitiateOutcome =
        initiate(remoteAddress, clientNonce, initiatorDeviceId = "peer-id", initiatorDeviceName = "Peer Device")

    @Test
    fun `correct proof from the bound address succeeds`() = runTest {
        var time = 0L
        val store = newStore { time }
        val clientNonce = PairingCrypto.generateNonce()

        val created = store.initiate(REMOTE_ADDRESS, clientNonce) as InitiateOutcome.Created
        val pin = store.currentPin.value!!
        val proof = proofFor(store, created, pin, clientNonce)

        val outcome = store.verify(REMOTE_ADDRESS, created.sessionId, proof)
        assertTrue(outcome is VerifyOutcome.Success)
    }

    @Test
    fun `wrong proof increments attempts then locks out at the limit`() = runTest {
        var time = 0L
        val store = newStore { time }
        val clientNonce = PairingCrypto.generateNonce()
        val created = store.initiate(REMOTE_ADDRESS, clientNonce) as InitiateOutcome.Created
        val badProof = ByteArray(32)

        val first = store.verify(REMOTE_ADDRESS, created.sessionId, badProof) as VerifyOutcome.WrongProof
        assertEquals(MAX_ATTEMPTS - 1, first.remainingAttempts)

        val second = store.verify(REMOTE_ADDRESS, created.sessionId, badProof) as VerifyOutcome.WrongProof
        assertEquals(MAX_ATTEMPTS - 2, second.remainingAttempts)

        val third = store.verify(REMOTE_ADDRESS, created.sessionId, badProof)
        assertTrue(third is VerifyOutcome.LockedOut)
    }

    @Test
    fun `expired session is rejected even with a correct proof`() = runTest {
        var time = 0L
        val store = newStore { time }
        val clientNonce = PairingCrypto.generateNonce()
        val created = store.initiate(REMOTE_ADDRESS, clientNonce) as InitiateOutcome.Created
        val pin = store.currentPin.value!!
        val proof = proofFor(store, created, pin, clientNonce)

        time = TTL_MILLIS + 1

        val outcome = store.verify(REMOTE_ADDRESS, created.sessionId, proof)
        assertTrue(outcome is VerifyOutcome.Expired)
    }

    @Test
    fun `verify from a different remote address is forbidden`() = runTest {
        var time = 0L
        val store = newStore { time }
        val clientNonce = PairingCrypto.generateNonce()
        val created = store.initiate(REMOTE_ADDRESS, clientNonce) as InitiateOutcome.Created
        val pin = store.currentPin.value!!
        val proof = proofFor(store, created, pin, clientNonce)

        val outcome = store.verify("10.0.0.99", created.sessionId, proof)
        assertTrue(outcome is VerifyOutcome.ForbiddenPeer)
    }

    @Test
    fun `concurrent initiate while a session is active is busy`() = runTest {
        var time = 0L
        val store = newStore { time }
        store.initiate(REMOTE_ADDRESS, PairingCrypto.generateNonce())

        val second = store.initiate("10.0.0.5", PairingCrypto.generateNonce())
        assertTrue(second is InitiateOutcome.Busy)
    }

    @Test
    fun `initiate after expiry mints a genuinely new session`() = runTest {
        var time = 0L
        val store = newStore { time }
        val first = store.initiate(REMOTE_ADDRESS, PairingCrypto.generateNonce()) as InitiateOutcome.Created
        val firstPin = store.currentPin.value

        time = TTL_MILLIS + 1

        val second = store.initiate(REMOTE_ADDRESS, PairingCrypto.generateNonce()) as InitiateOutcome.Created
        val secondPin = store.currentPin.value

        org.junit.Assert.assertNotEquals(first.sessionId, second.sessionId)
        org.junit.Assert.assertNotEquals(firstPin, secondPin)
    }

    @Test
    fun `initiate after lockout mints a genuinely new session`() = runTest {
        var time = 0L
        val store = newStore { time }
        val clientNonce = PairingCrypto.generateNonce()
        val created = store.initiate(REMOTE_ADDRESS, clientNonce) as InitiateOutcome.Created
        val badProof = ByteArray(32)
        repeat(MAX_ATTEMPTS) { store.verify(REMOTE_ADDRESS, created.sessionId, badProof) }

        val second = store.initiate(REMOTE_ADDRESS, PairingCrypto.generateNonce())
        assertTrue(second is InitiateOutcome.Created)
        assertTrue((second as InitiateOutcome.Created).sessionId != created.sessionId)
    }

    @Test
    fun `successful verify publishes the paired session with the initiator identity`() = runTest {
        var time = 0L
        val store = newStore { time }
        val clientNonce = PairingCrypto.generateNonce()

        val created = store.initiate(
            remoteAddress = REMOTE_ADDRESS,
            clientNonce = clientNonce,
            initiatorDeviceId = "peer-device-id",
            initiatorDeviceName = "Peer's Pixel"
        ) as InitiateOutcome.Created
        val pin = store.currentPin.value!!
        val proof = proofFor(store, created, pin, clientNonce)

        assertTrue(store.pairedSession.value == null)
        store.verify(REMOTE_ADDRESS, created.sessionId, proof)

        val paired = store.pairedSession.value!!
        assertEquals("peer-device-id", paired.peerDeviceId)
        assertEquals("Peer's Pixel", paired.peerDeviceName)
        assertEquals(created.sessionId, paired.sessionId)
        assertTrue(store.currentPin.value == null)
    }

    @Test
    fun `reset clears paired session and pin`() = runTest {
        var time = 0L
        val store = newStore { time }
        val clientNonce = PairingCrypto.generateNonce()
        val created = store.initiate(REMOTE_ADDRESS, clientNonce) as InitiateOutcome.Created
        val pin = store.currentPin.value!!
        val proof = proofFor(store, created, pin, clientNonce)
        store.verify(REMOTE_ADDRESS, created.sessionId, proof)

        store.reset()

        assertTrue(store.pairedSession.value == null)
        assertTrue(store.currentPin.value == null)
    }
}
