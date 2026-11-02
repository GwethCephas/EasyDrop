package com.cephcoding.easydrop.core.network.server

import kotlinx.serialization.Serializable

@Serializable
data class StatusResponse(
    val deviceId: String,
    val deviceName: String,
    val protocolVersion: Int
)

@Serializable
data class PairingInitiateRequest(
    val initiatorDeviceId: String,
    val initiatorDeviceName: String,
    val clientNonce: String
)

@Serializable
data class PairingInitiateResponse(
    val sessionId: String,
    val salt: String,
    val serverNonce: String,
    val iterations: Int,
    val expiresAtEpochMillis: Long
)

@Serializable
data class PairingVerifyRequest(
    val sessionId: String,
    val clientProof: String
)

@Serializable
data class PairingVerifyResponse(
    val success: Boolean,
    val serverProof: String,
    val sessionToken: String,
    val expiresAtEpochMillis: Long
)

@Serializable
data class PairingErrorResponse(
    val reason: String,
    val remainingAttempts: Int? = null
)
