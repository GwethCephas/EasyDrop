package com.cephcoding.easydrop.feature.receive

sealed interface ReceiveModeUiState {
    data object Idle : ReceiveModeUiState
    data object Starting : ReceiveModeUiState
    data class Discoverable(val deviceDisplayName: String, val pin: String?) : ReceiveModeUiState
    data class Paired(val peerDeviceName: String) : ReceiveModeUiState
    data class Failed(val message: String) : ReceiveModeUiState
}
