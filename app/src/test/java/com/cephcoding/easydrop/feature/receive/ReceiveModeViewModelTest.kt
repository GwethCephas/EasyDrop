package com.cephcoding.easydrop.feature.receive

import android.content.Context
import app.cash.turbine.test
import com.cephcoding.easydrop.core.datastore.UserPreferences
import com.cephcoding.easydrop.core.datastore.UserPreferencesRepository
import com.cephcoding.easydrop.core.network.connection.ReceivingState
import com.cephcoding.easydrop.core.network.connection.ResponderConnectionSession
import com.cephcoding.easydrop.core.network.model.PairedSession
import com.cephcoding.easydrop.core.transfer.engine.TransferEngine
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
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
class ReceiveModeViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun preferencesRepository(name: String = "Pixel 9") = object : UserPreferencesRepository {
        override val userPreferences = flowOf(UserPreferences(deviceId = "device-1", deviceDisplayName = name))
        override suspend fun setDeviceDisplayName(name: String) = error("Not used in this test")
    }

    private fun transferEngine(): TransferEngine {
        val engine = mockk<TransferEngine>()
        every { engine.incomingRequest } returns flowOf(null)
        return engine
    }

    private fun context(): Context = mockk(relaxed = true)

    @Test
    fun `uiState maps Idle`() = runTest {
        val session = mockk<ResponderConnectionSession>()
        every { session.state } returns flowOf(ReceivingState.Idle)
        every { session.currentPin } returns MutableStateFlow(null)

        val viewModel = ReceiveModeViewModel(session, preferencesRepository(), transferEngine(), context())

        viewModel.uiState.test {
            assertEquals(ReceiveModeUiState.Idle, awaitItem())
        }
    }

    @Test
    fun `uiState maps Discoverable with pin and device name`() = runTest {
        val session = mockk<ResponderConnectionSession>()
        every { session.state } returns flowOf(ReceivingState.Discoverable)
        every { session.currentPin } returns MutableStateFlow("123456")

        val viewModel = ReceiveModeViewModel(session, preferencesRepository("My Pixel"), transferEngine(), context())

        viewModel.uiState.test {
            assertEquals(ReceiveModeUiState.Idle, awaitItem())
            val state = awaitItem()
            assertTrue(state is ReceiveModeUiState.Discoverable)
            assertEquals("My Pixel", (state as ReceiveModeUiState.Discoverable).deviceDisplayName)
            assertEquals("123456", state.pin)
        }
    }

    @Test
    fun `uiState maps Paired`() = runTest {
        val pairedSession = PairedSession(
            sessionId = "session-1",
            token = "token",
            peerDeviceId = "peer-id",
            peerDeviceName = "Peer Device",
            establishedAt = 0L
        )
        val session = mockk<ResponderConnectionSession>()
        every { session.state } returns flowOf(ReceivingState.Paired(pairedSession))
        every { session.currentPin } returns MutableStateFlow(null)

        val viewModel = ReceiveModeViewModel(session, preferencesRepository(), transferEngine(), context())

        viewModel.uiState.test {
            assertEquals(ReceiveModeUiState.Idle, awaitItem())
            val state = awaitItem()
            assertTrue(state is ReceiveModeUiState.Paired)
            assertEquals("Peer Device", (state as ReceiveModeUiState.Paired).peerDeviceName)
        }
    }

    @Test
    fun `uiState maps Failed`() = runTest {
        val session = mockk<ResponderConnectionSession>()
        every { session.state } returns flowOf(ReceivingState.Failed("boom"))
        every { session.currentPin } returns MutableStateFlow(null)

        val viewModel = ReceiveModeViewModel(session, preferencesRepository(), transferEngine(), context())

        viewModel.uiState.test {
            assertEquals(ReceiveModeUiState.Idle, awaitItem())
            val state = awaitItem()
            assertTrue(state is ReceiveModeUiState.Failed)
        }
    }

    @Test
    fun `startReceiving and stopReceiving delegate to the session`() = runTest {
        val session = mockk<ResponderConnectionSession>()
        every { session.state } returns flowOf(ReceivingState.Idle)
        every { session.currentPin } returns MutableStateFlow(null)
        coEvery { session.startReceiving() } just Runs
        coEvery { session.stopReceiving() } just Runs

        val viewModel = ReceiveModeViewModel(session, preferencesRepository(), transferEngine(), context())

        viewModel.startReceiving()
        viewModel.stopReceiving()
        testDispatcher.scheduler.advanceUntilIdle()

        coVerify { session.startReceiving() }
        coVerify { session.stopReceiving() }
    }

    @Test
    fun `acceptIncoming delegates to the transfer engine`() = runTest {
        val session = mockk<ResponderConnectionSession>()
        every { session.state } returns flowOf(ReceivingState.Idle)
        every { session.currentPin } returns MutableStateFlow(null)
        val engine = transferEngine()
        every { engine.respondToIncoming(any(), any()) } just Runs

        val viewModel = ReceiveModeViewModel(session, preferencesRepository(), engine, context())

        viewModel.acceptIncoming("transfer-1")

        verify { engine.respondToIncoming("transfer-1", true) }
    }

    @Test
    fun `rejectIncoming delegates to the transfer engine`() = runTest {
        val session = mockk<ResponderConnectionSession>()
        every { session.state } returns flowOf(ReceivingState.Idle)
        every { session.currentPin } returns MutableStateFlow(null)
        val engine = transferEngine()
        every { engine.respondToIncoming(any(), any()) } just Runs

        val viewModel = ReceiveModeViewModel(session, preferencesRepository(), engine, context())

        viewModel.rejectIncoming("transfer-1")

        verify { engine.respondToIncoming("transfer-1", false) }
    }
}
