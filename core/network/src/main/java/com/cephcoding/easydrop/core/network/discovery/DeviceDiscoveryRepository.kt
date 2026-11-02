package com.cephcoding.easydrop.core.network.discovery

import com.cephcoding.easydrop.core.network.model.DiscoveredDevice
import kotlinx.coroutines.flow.Flow

interface DeviceDiscoveryRepository {
    val devices: Flow<List<DiscoveredDevice>>
    fun start()
    fun stop()
}
