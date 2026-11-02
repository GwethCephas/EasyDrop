package com.cephcoding.easydrop.core.network.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingCryptoTest {

    @Test
    fun `generatePin always produces six digits`() {
        repeat(200) {
            val pin = PairingCrypto.generatePin()
            assertEquals(6, pin.length)
            assertTrue(pin.all { it.isDigit() })
        }
    }

    @Test
    fun `generateSalt and generateNonce produce different bytes each call`() {
        val first = PairingCrypto.generateSalt()
        val second = PairingCrypto.generateSalt()
        assertFalse(first.contentEquals(second))

        val nonceA = PairingCrypto.generateNonce()
        val nonceB = PairingCrypto.generateNonce()
        assertFalse(nonceA.contentEquals(nonceB))
    }

    @Test
    fun `deriveKey is deterministic for identical inputs`() {
        val salt = PairingCrypto.generateSalt()
        val keyA = PairingCrypto.deriveKey("123456", salt, 100)
        val keyB = PairingCrypto.deriveKey("123456", salt, 100)
        assertTrue(keyA.contentEquals(keyB))
    }

    @Test
    fun `deriveKey differs for different salts`() {
        val keyA = PairingCrypto.deriveKey("123456", PairingCrypto.generateSalt(), 100)
        val keyB = PairingCrypto.deriveKey("123456", PairingCrypto.generateSalt(), 100)
        assertFalse(keyA.contentEquals(keyB))
    }

    @Test
    fun `clientProof and serverProof differ even with the same key and nonces`() {
        val key = PairingCrypto.deriveKey("123456", PairingCrypto.generateSalt(), 100)
        val clientNonce = PairingCrypto.generateNonce()
        val serverNonce = PairingCrypto.generateNonce()
        val sessionId = "session-1"

        val clientProof = PairingCrypto.clientProof(key, clientNonce, serverNonce, sessionId)
        val serverProof = PairingCrypto.serverProof(key, serverNonce, clientNonce, sessionId)

        assertFalse(clientProof.contentEquals(serverProof))
    }

    @Test
    fun `clientProof is reproducible from the same inputs`() {
        val key = PairingCrypto.deriveKey("123456", PairingCrypto.generateSalt(), 100)
        val clientNonce = PairingCrypto.generateNonce()
        val serverNonce = PairingCrypto.generateNonce()
        val sessionId = "session-1"

        val proofA = PairingCrypto.clientProof(key, clientNonce, serverNonce, sessionId)
        val proofB = PairingCrypto.clientProof(key, clientNonce, serverNonce, sessionId)

        assertTrue(proofA.contentEquals(proofB))
    }

    @Test
    fun `constantTimeEquals matches equal arrays and rejects different ones`() {
        val a = byteArrayOf(1, 2, 3)
        val b = byteArrayOf(1, 2, 3)
        val c = byteArrayOf(1, 2, 4)

        assertTrue(PairingCrypto.constantTimeEquals(a, b))
        assertFalse(PairingCrypto.constantTimeEquals(a, c))
    }
}
