package com.cephcoding.easydrop.feature.manualconnect

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private val IPV4_REGEX = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")

internal fun isValidHost(host: String): Boolean {
    val match = IPV4_REGEX.matchEntire(host.trim()) ?: return false
    return match.groupValues.drop(1).all { part -> part.toIntOrNull()?.let { it in 0..255 } == true }
}

internal fun isValidPort(port: String): Boolean = port.trim().toIntOrNull()?.let { it in 1..65535 } == true

class ManualConnectViewModel : ViewModel() {

    private val mutableUiState = MutableStateFlow(ManualConnectUiState())
    val uiState: StateFlow<ManualConnectUiState> = mutableUiState.asStateFlow()

    fun onHostChanged(value: String) {
        mutableUiState.value = mutableUiState.value.copy(
            host = value,
            hostError = value.isNotBlank() && !isValidHost(value)
        )
    }

    fun onPortChanged(value: String) {
        mutableUiState.value = mutableUiState.value.copy(
            port = value,
            portError = value.isNotBlank() && !isValidPort(value)
        )
    }
}
