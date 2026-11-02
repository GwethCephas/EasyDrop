package com.cephcoding.easydrop.feature.transfermanager

import app.cash.turbine.test
import com.cephcoding.easydrop.core.transfer.engine.TransferEngine
import com.cephcoding.easydrop.core.transfer.model.Transfer
import com.cephcoding.easydrop.core.transfer.model.TransferDirection
import com.cephcoding.easydrop.core.transfer.model.TransferMetadata
import com.cephcoding.easydrop.core.transfer.model.TransferState
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
class TransferManagerViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun transfer(id: String, updatedAt: Long, state: TransferState = TransferState.TRANSFERRING) = Transfer(
        transferId = id, peerDeviceId = "peer", peerDeviceName = "Peer",
        direction = TransferDirection.SEND,
        metadata = TransferMetadata("f.bin", 100L, "application/octet-stream", 10, 10, "a".repeat(64)),
        state = state, committedBytes = 50L, sourceUri = "content://x",
        stagingPath = null, destinationUri = null, failureReason = null, createdAt = 0L, updatedAt = updatedAt
    )

    @Test
    fun `uiState maps transfers sorted by most recently updated first`() = runTest {
        val engine = mockk<TransferEngine>()
        every { engine.transfers } returns flowOf(listOf(transfer("old", 1L), transfer("new", 2L)))

        val viewModel = TransferManagerViewModel(engine)

        viewModel.uiState.test {
            assertEquals(TransferManagerUiState.Loading, awaitItem())
            val state = awaitItem()
            assertTrue(state is TransferManagerUiState.Content)
            val ids = (state as TransferManagerUiState.Content).transfers.map { it.transferId }
            assertEquals(listOf("new", "old"), ids)
        }
    }

    @Test
    fun `pause resume and cancel delegate to the engine`() = runTest {
        val engine = mockk<TransferEngine>()
        every { engine.transfers } returns flowOf(emptyList())
        every { engine.pause(any()) } returns Unit
        every { engine.resume(any()) } returns Unit
        every { engine.cancel(any()) } returns Unit

        val viewModel = TransferManagerViewModel(engine)
        viewModel.pause("t1")
        viewModel.resume("t2")
        viewModel.cancel("t3")

        verify { engine.pause("t1") }
        verify { engine.resume("t2") }
        verify { engine.cancel("t3") }
    }
}
