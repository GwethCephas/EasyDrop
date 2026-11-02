package com.cephcoding.easydrop.core.network.crypto

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

private const val HMAC_ALGORITHM = "HmacSHA256"
private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
private const val DERIVED_KEY_BITS = 256
private const val PAIRING_LABEL = "easydrop-pair-v1:"

object PairingCrypto {
    private val secureRandom = SecureRandom()
    private val pairingLabelBytes = PAIRING_LABEL.toByteArray(Charsets.UTF_8)

    fun generatePin(): String = secureRandom.nextInt(1_000_000).toString().padStart(6, '0')

    fun generateSalt(): ByteArray = randomBytes(16)

    fun generateNonce(): ByteArray = randomBytes(16)

    fun generateToken(): ByteArray = randomBytes(32)

    fun deriveKey(pin: String, salt: ByteArray, iterations: Int): ByteArray {
        val factory = SecretKeyFactory.getInstance(PBKDF2_ALGORITHM)
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, DERIVED_KEY_BITS)
        return factory.generateSecret(spec).encoded
    }

    fun hmac(key: ByteArray, vararg parts: ByteArray): ByteArray {
        val mac = Mac.getInstance(HMAC_ALGORITHM)
        mac.init(SecretKeySpec(key, HMAC_ALGORITHM))
        parts.forEach(mac::update)
        return mac.doFinal()
    }

    /** Single source of truth for the client->server proof byte layout; the server must match this exactly. */
    fun clientProof(derivedKey: ByteArray, clientNonce: ByteArray, serverNonce: ByteArray, sessionId: String): ByteArray =
        hmac(derivedKey, pairingLabelBytes, clientNonce, serverNonce, sessionId.toByteArray(Charsets.UTF_8))

    /** Mutual proof with nonces reversed relative to [clientProof] so the two proofs are never identical bytes. */
    fun serverProof(derivedKey: ByteArray, serverNonce: ByteArray, clientNonce: ByteArray, sessionId: String): ByteArray =
        hmac(derivedKey, pairingLabelBytes, serverNonce, clientNonce, sessionId.toByteArray(Charsets.UTF_8))

    fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean = MessageDigest.isEqual(a, b)

    private fun randomBytes(size: Int): ByteArray {
        val bytes = ByteArray(size)
        secureRandom.nextBytes(bytes)
        return bytes
    }
}
