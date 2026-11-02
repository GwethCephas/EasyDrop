package com.cephcoding.easydrop.core.network.model

const val EASYDROP_PROTOCOL_VERSION = 1

data class DiscoveredDevice(
    val serviceName: String,
    val deviceId: String,
    val deviceName: String,
    val host: String,
    val port: Int,
    val protocolVersion: Int
)

fun DiscoveredDevice.toConnectionTarget(): ConnectionTarget = ConnectionTarget(
    host = host,
    port = port,
    deviceName = deviceName,
    deviceId = deviceId
)

data class ConnectionTarget(
    val host: String,
    val port: Int,
    val deviceName: String? = null,
    val deviceId: String? = null
)

data class PairedSession(
    val sessionId: String,
    val token: String,
    val peerDeviceId: String,
    val peerDeviceName: String,
    val establishedAt: Long
)

sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data class Connecting(val target: ConnectionTarget) : ConnectionState
    data class AwaitingPairing(val sessionId: String) : ConnectionState
    data class Authenticating(val sessionId: String) : ConnectionState
    data class Connected(val session: PairedSession) : ConnectionState
    data class Failed(val message: String) : ConnectionState
    data object Disconnecting : ConnectionState
}
