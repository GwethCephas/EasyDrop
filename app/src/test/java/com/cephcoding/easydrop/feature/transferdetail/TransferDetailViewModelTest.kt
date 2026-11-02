package com.cephcoding.easydrop.feature.transferdetail

import android.content.Context
import app.cash.turbine.test
import com.cephcoding.easydrop.core.transfer.data.TransferRepository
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
import kotlinx.coroutines.flow.MutableStateFlow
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
class TransferDetailViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun transfer(id: String) = Transfer(
        transferId = id, peerDeviceId = "peer", peerDeviceName = "Peer",
        direction = TransferDirection.RECEIVE,
        metadata = TransferMetadata("f.bin", 100L, "application/octet-stream", 10, 10, "a".repeat(64)),
        state = TransferState.COMPLETED, committedBytes = 100L, sourceUri = null,
        stagingPath = "/staging/$id.part", destinationUri = null, failureReason = null, createdAt = 0L, updatedAt = 0L
    )

    @Test
    fun `observe surfaces Content once the matching transfer appears`() = runTest {
        val transfersFlow = MutableStateFlow(listOf(transfer("t1")))
        val engine = mockk<TransferEngine>()
        every { engine.transfers } returns transfersFlow
        val repository = mockk<TransferRepository>()
        val context = mockk<Context>(relaxed = true)

        val viewModel = TransferDetailViewModel(engine, repository, context)

        viewModel.uiState.test {
            assertEquals(TransferDetailUiState.Loading, awaitItem())
            viewModel.observe("t1")
            val state = awaitItem()
            assertTrue(state is TransferDetailUiState.Content)
            assertEquals("t1", (state as TransferDetailUiState.Content).transfer.transferId)
        }
    }

    @Test
    fun `observe surfaces Error when no transfer matches the requested id`() = runTest {
        val engine = mockk<TransferEngine>()
        every { engine.transfers } returns MutableStateFlow(listOf(transfer("other")))
        val repository = mockk<TransferRepository>()
        val context = mockk<Context>(relaxed = true)

        val viewModel = TransferDetailViewModel(engine, repository, context)

        viewModel.uiState.test {
            assertEquals(TransferDetailUiState.Loading, awaitItem())
            viewModel.observe("missing")
            val state = awaitItem()
            assertTrue(state is TransferDetailUiState.Error)
        }
    }

    @Test
    fun `pause resume and cancel delegate to the engine`() = runTest {
        val engine = mockk<TransferEngine>()
        every { engine.transfers } returns MutableStateFlow(emptyList())
        every { engine.pause(any()) } returns Unit
        every { engine.resume(any()) } returns Unit
        every { engine.cancel(any()) } returns Unit
        val repository = mockk<TransferRepository>()
        val context = mockk<Context>(relaxed = true)

        val viewModel = TransferDetailViewModel(engine, repository, context)
        viewModel.pause("t1")
        viewModel.resume("t1")
        viewModel.cancel("t1")

        verify { engine.pause("t1") }
        verify { engine.resume("t1") }
        verify { engine.cancel("t1") }
    }
}
