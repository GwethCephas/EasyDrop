package com.cephcoding.easydrop.core.network.discovery

import com.cephcoding.easydrop.core.network.model.DiscoveredDevice

internal sealed interface DiscoveryEvent {
    data class Found(val device: DiscoveredDevice) : DiscoveryEvent
    data class Lost(val serviceName: String) : DiscoveryEvent
}

internal fun reduceDiscovery(
    current: Map<String, DiscoveredDevice>,
    event: DiscoveryEvent
): Map<String, DiscoveredDevice> = when (event) {
    is DiscoveryEvent.Found -> current + (event.device.serviceName to event.device)
    is DiscoveryEvent.Lost -> current - event.serviceName
}
