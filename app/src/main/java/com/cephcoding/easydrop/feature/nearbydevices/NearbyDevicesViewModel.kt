package com.cephcoding.easydrop.feature.nearbydevices

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cephcoding.easydrop.core.network.discovery.DeviceDiscoveryRepository
import com.cephcoding.easydrop.core.network.model.DiscoveredDevice
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

class NearbyDevicesViewModel(
    private val discoveryRepository: DeviceDiscoveryRepository
) : ViewModel() {

    val uiState: StateFlow<NearbyDevicesUiState> = discoveryRepository.devices
        .map<List<DiscoveredDevice>, NearbyDevicesUiState> { devices ->
            if (devices.isEmpty()) NearbyDevicesUiState.Empty else NearbyDevicesUiState.Content(devices)
        }
        .catch { throwable -> emit(NearbyDevicesUiState.Error(throwable.message ?: "Unable to search for nearby devices")) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = NearbyDevicesUiState.Loading
        )

    private var started = false

    fun startDiscovery() {
        if (started) return
        started = true
        discoveryRepository.start()
    }

    fun retry() {
        discoveryRepository.stop()
        discoveryRepository.start()
    }

    override fun onCleared() {
        discoveryRepository.stop()
        super.onCleared()
    }
}
