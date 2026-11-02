package com.cephcoding.easydrop.feature.nearbydevices

import com.cephcoding.easydrop.core.network.model.DiscoveredDevice

sealed interface NearbyDevicesUiState {
    data object Loading : NearbyDevicesUiState
    data class Content(val devices: List<DiscoveredDevice>) : NearbyDevicesUiState
    data object Empty : NearbyDevicesUiState
    data class Error(val message: String) : NearbyDevicesUiState
}
