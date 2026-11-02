package com.cephcoding.easydrop.core.transfer.server

import com.cephcoding.easydrop.core.network.crypto.PairingCrypto
import com.cephcoding.easydrop.core.network.pairing.PairingSessionStore
import com.cephcoding.easydrop.core.transfer.crypto.TransferHashing
import com.cephcoding.easydrop.core.transfer.data.TransferRepository
import com.cephcoding.easydrop.core.transfer.model.PeerBinding

object TransferHeaders {
    const val TOKEN = "X-EasyDrop-Token"
    const val OFFSET = "X-EasyDrop-Offset"
}

data class AuthenticatedPeer(val deviceId: String, val deviceName: String)

/**
 * Validates the `X-EasyDrop-Token` bearer header every transfer route requires. Checks the live,
 * in-memory [PairingSessionStore.pairedSession] first (the common case — the pairing that
 * produced this token is still in memory). If that's empty (process restart wiped it), falls back
 * to the persisted [PeerBinding] hash, which is exactly why PairingSessionStore's RAM-only token
 * doesn't break resume-after-restart. A successful in-memory match opportunistically (re-)persists
 * the binding, since that's the only path that actually needs it to exist by the time anything
 * might restart mid-transfer.
 */
class TransferAuthenticator(
    private val sessionStore: PairingSessionStore,
    private val repository: TransferRepository
) {
    suspend fun authenticate(token: String?): AuthenticatedPeer? {
        if (token.isNullOrBlank()) return null

        val paired = sessionStore.pairedSession.value
        if (paired != null && tokensMatch(paired.token, token)) {
            repository.upsertPeerBinding(
                PeerBinding(
                    peerDeviceId = paired.peerDeviceId,
                    peerDeviceName = paired.peerDeviceName,
                    sessionId = paired.sessionId,
                    tokenHash = TransferHashing.sha256Hex(token),
                    establishedAt = paired.establishedAt
                )
            )
            return AuthenticatedPeer(paired.peerDeviceId, paired.peerDeviceName)
        }

        val binding = repository.findPeerBindingByTokenHash(TransferHashing.sha256Hex(token)) ?: return null
        return AuthenticatedPeer(binding.peerDeviceId, binding.peerDeviceName)
    }

    private fun tokensMatch(expected: String, actual: String): Boolean =
        PairingCrypto.constantTimeEquals(
            expected.toByteArray(Charsets.UTF_8),
            actual.toByteArray(Charsets.UTF_8)
        )
}
