package com.cephcoding.easydrop.core.network.discovery

import com.cephcoding.easydrop.core.network.model.DiscoveredDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DiscoveryReducerTest {

    private fun device(serviceName: String, deviceName: String = "Device") = DiscoveredDevice(
        serviceName = serviceName,
        deviceId = "id-$serviceName",
        deviceName = deviceName,
        host = "192.168.1.10",
        port = 54321,
        protocolVersion = 1
    )

    @Test
    fun `found service is added`() {
        val result = reduceDiscovery(emptyMap(), DiscoveryEvent.Found(device("svc-a")))

        assertEquals(1, result.size)
        assertEquals("svc-a", result["svc-a"]?.serviceName)
    }

    @Test
    fun `re-found service does not duplicate`() {
        val first = reduceDiscovery(emptyMap(), DiscoveryEvent.Found(device("svc-a")))
        val second = reduceDiscovery(first, DiscoveryEvent.Found(device("svc-a")))

        assertEquals(1, second.size)
    }

    @Test
    fun `lost service is removed by serviceName with no TXT present in the event`() {
        val found = reduceDiscovery(emptyMap(), DiscoveryEvent.Found(device("svc-a")))
        val lost = reduceDiscovery(found, DiscoveryEvent.Lost("svc-a"))

        assertNull(lost["svc-a"])
        assertEquals(0, lost.size)
    }

    @Test
    fun `two devices with identical device name stay distinct entries`() {
        var result = reduceDiscovery(emptyMap(), DiscoveryEvent.Found(device("svc-a", deviceName = "Pixel")))
        result = reduceDiscovery(result, DiscoveryEvent.Found(device("svc-b", deviceName = "Pixel")))

        assertEquals(2, result.size)
        assertEquals("Pixel", result["svc-a"]?.deviceName)
        assertEquals("Pixel", result["svc-b"]?.deviceName)
    }

    @Test
    fun `losing one service does not affect another`() {
        var result = reduceDiscovery(emptyMap(), DiscoveryEvent.Found(device("svc-a")))
        result = reduceDiscovery(result, DiscoveryEvent.Found(device("svc-b")))
        result = reduceDiscovery(result, DiscoveryEvent.Lost("svc-a"))

        assertEquals(1, result.size)
        assertEquals("svc-b", result["svc-b"]?.serviceName)
    }
}
