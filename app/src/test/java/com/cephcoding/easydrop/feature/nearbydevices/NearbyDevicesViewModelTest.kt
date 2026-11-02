package com.cephcoding.easydrop.feature.nearbydevices

import app.cash.turbine.test
import com.cephcoding.easydrop.core.network.discovery.DeviceDiscoveryRepository
import com.cephcoding.easydrop.core.network.model.DiscoveredDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NearbyDevicesViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun device(name: String) = DiscoveredDevice(
        serviceName = name,
        deviceId = "id-$name",
        deviceName = name,
        host = "192.168.1.5",
        port = 1234,
        protocolVersion = 1
    )

    @Test
    fun `uiState emits Empty when no devices are discovered`() = runTest {
        val repository = FakeDeviceDiscoveryRepository(flow { emit(emptyList()) })
        val viewModel = NearbyDevicesViewModel(repository)

        viewModel.uiState.test {
            assertEquals(NearbyDevicesUiState.Loading, awaitItem())
            assertEquals(NearbyDevicesUiState.Empty, awaitItem())
        }
    }

    @Test
    fun `uiState emits Content when devices are discovered`() = runTest {
        val repository = FakeDeviceDiscoveryRepository(flow { emit(listOf(device("Pixel"))) })
        val viewModel = NearbyDevicesViewModel(repository)

        viewModel.uiState.test {
            assertEquals(NearbyDevicesUiState.Loading, awaitItem())
            val content = awaitItem()
            assertTrue(content is NearbyDevicesUiState.Content)
            assertEquals(1, (content as NearbyDevicesUiState.Content).devices.size)
        }
    }

    @Test
    fun `uiState emits Error when discovery fails`() = runTest {
        val repository = FakeDeviceDiscoveryRepository(flow { throw IllegalStateException("boom") })
        val viewModel = NearbyDevicesViewModel(repository)

        viewModel.uiState.test {
            assertEquals(NearbyDevicesUiState.Loading, awaitItem())
            val error = awaitItem()
            assertTrue(error is NearbyDevicesUiState.Error)
        }
    }

    @Test
    fun `startDiscovery only starts the repository once`() {
        val repository = FakeDeviceDiscoveryRepository(flow { emit(emptyList()) })
        val viewModel = NearbyDevicesViewModel(repository)

        viewModel.startDiscovery()
        viewModel.startDiscovery()

        assertEquals(1, repository.startCount)
    }

    private class FakeDeviceDiscoveryRepository(
        override val devices: Flow<List<DiscoveredDevice>>
    ) : DeviceDiscoveryRepository {
        var startCount = 0
        var stopCount = 0
        override fun start() {
            startCount++
        }

        override fun stop() {
            stopCount++
        }
    }
}
