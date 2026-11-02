package com.cephcoding.easydrop.feature.manualconnect

data class ManualConnectUiState(
    val host: String = "",
    val port: String = "",
    val hostError: Boolean = false,
    val portError: Boolean = false
) {
    val canConnect: Boolean
        get() = host.isNotBlank() && !hostError && port.isNotBlank() && !portError
}
