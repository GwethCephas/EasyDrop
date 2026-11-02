package com.cephcoding.easydrop.core.transfer.model

/** Receiver-side durable record of the last completed pairing with a peer, keyed by peer device ID. */
data class PeerBinding(
    val peerDeviceId: String,
    val peerDeviceName: String,
    val sessionId: String,
    val tokenHash: String,
    val establishedAt: Long
)

/**
 * Sender-side: everything needed to keep talking to a peer after pairing — the handoff
 * [com.cephcoding.easydrop.core.transfer.engine.PeerSessionRegistry] exists for, durable via Room
 * so a sender can resume/cancel after a process restart. Holds the raw token deliberately — see
 * [com.cephcoding.easydrop.core.transfer.data.PeerSessionEntity]'s doc for why that's safe here.
 */
data class PeerSession(
    val sessionId: String,
    val peerDeviceId: String,
    val peerDeviceName: String,
    val host: String,
    val port: Int,
    val token: String,
    val establishedAt: Long
)
