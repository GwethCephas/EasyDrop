package com.cephcoding.easydrop.feature.pairing

sealed interface PairingUiState {
    data object Connecting : PairingUiState
    data class AwaitingPin(val remoteDeviceName: String) : PairingUiState
    data object Authenticating : PairingUiState
    data class Connected(val sessionId: String, val remoteDeviceName: String) : PairingUiState
    data class Failed(val message: String) : PairingUiState
}
