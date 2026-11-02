package com.cephcoding.easydrop.core.transfer.engine

import com.cephcoding.easydrop.core.network.model.ConnectionTarget
import com.cephcoding.easydrop.core.network.model.PairedSession
import com.cephcoding.easydrop.core.transfer.data.TransferRepository
import com.cephcoding.easydrop.core.transfer.model.PeerSession
import java.util.concurrent.ConcurrentHashMap

/**
 * Client-side analogue of [com.cephcoding.easydrop.core.network.pairing.PairingSessionStore] — an
 * in-memory-first, Room-backed handoff from a completed pairing to the transfer feature.
 *
 * [PairedSession] alone isn't enough to reach the peer again (it has no host/port), so this pairs
 * it with the [ConnectionTarget] that was already known before pairing even started, and persists
 * the combination so a sender can still resume or cancel a transfer after its own process was
 * killed mid-transfer — without persistence here, that reliability requirement is unreachable.
 *
 * Deliberately never put on a navigation back-stack: nav args land in `SavedStateHandle`/nav debug
 * tooling, which is the wrong place for a bearer token. Only the opaque `sessionId` crosses that
 * boundary; everything else is looked up here.
 */
class PeerSessionRegistry(
    private val repository: TransferRepository
) {
    private val cache = ConcurrentHashMap<String, PeerSession>()

    suspend fun register(target: ConnectionTarget, session: PairedSession) {
        val peerSession = PeerSession(
            sessionId = session.sessionId,
            peerDeviceId = session.peerDeviceId,
            peerDeviceName = session.peerDeviceName,
            host = target.host,
            port = target.port,
            token = session.token,
            establishedAt = session.establishedAt
        )
        cache[peerSession.sessionId] = peerSession
        repository.upsertPeerSession(peerSession)
    }

    suspend fun find(sessionId: String): PeerSession? =
        cache[sessionId] ?: repository.findPeerSession(sessionId)?.also { cache[sessionId] = it }

    suspend fun findLatestForDevice(peerDeviceId: String): PeerSession? =
        cache.values.filter { it.peerDeviceId == peerDeviceId }.maxByOrNull { it.establishedAt }
            ?: repository.findLatestPeerSessionForDevice(peerDeviceId)?.also { cache[it.sessionId] = it }
}
