package com.cephcoding.easydrop.feature.mediaviewer

import app.cash.turbine.test
import com.cephcoding.easydrop.core.transfer.data.TransferRepository
import com.cephcoding.easydrop.core.transfer.io.TransferSourceReader
import com.cephcoding.easydrop.core.transfer.model.MediaSource
import com.cephcoding.easydrop.core.transfer.model.Transfer
import com.cephcoding.easydrop.core.transfer.model.TransferDirection
import com.cephcoding.easydrop.core.transfer.model.TransferMetadata
import com.cephcoding.easydrop.core.transfer.model.TransferState
import com.cephcoding.easydrop.media.MediaSourceResolver
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
class ImageViewerViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun transfer(
        id: String,
        direction: TransferDirection = TransferDirection.SEND,
        sourceUri: String? = "content://source",
        stagingPath: String? = null,
        destinationUri: String? = null
    ) = Transfer(
        transferId = id, peerDeviceId = "peer", peerDeviceName = "Peer",
        direction = direction,
        metadata = TransferMetadata("photo.jpg", 100L, "image/jpeg", 10, 10, "a".repeat(64)),
        state = TransferState.COMPLETED, committedBytes = 100L, sourceUri = sourceUri,
        stagingPath = stagingPath, destinationUri = destinationUri, failureReason = null, createdAt = 0L, updatedAt = 0L
    )

    private fun resolver(repository: TransferRepository, reader: TransferSourceReader) =
        MediaSourceResolver(repository, reader)

    @Test
    fun `observe surfaces Content when the source is reachable`() = runTest {
        val repository = mockk<TransferRepository>()
        coEvery { repository.find("t1") } returns transfer("t1")
        val reader = mockk<TransferSourceReader>()
        every { reader.isReadable("content://source") } returns true

        val viewModel = ImageViewerViewModel(resolver(repository, reader))

        viewModel.uiState.test {
            assertEquals(MediaViewerUiState.Loading, awaitItem())
            viewModel.observe("t1")
            val state = awaitItem()
            assertTrue(state is MediaViewerUiState.Content)
            assertEquals(MediaSource.ContentUri("content://source"), (state as MediaViewerUiState.Content).mediaSource)
        }
    }

    @Test
    fun `observe surfaces Unavailable when the source is no longer reachable`() = runTest {
        val repository = mockk<TransferRepository>()
        coEvery { repository.find("t1") } returns transfer("t1")
        val reader = mockk<TransferSourceReader>()
        every { reader.isReadable("content://source") } returns false

        val viewModel = ImageViewerViewModel(resolver(repository, reader))

        viewModel.uiState.test {
            assertEquals(MediaViewerUiState.Loading, awaitItem())
            viewModel.observe("t1")
            assertTrue(awaitItem() is MediaViewerUiState.Unavailable)
        }
    }

    @Test
    fun `observe surfaces Unavailable when no transfer matches the requested id`() = runTest {
        val repository = mockk<TransferRepository>()
        coEvery { repository.find("missing") } returns null
        val reader = mockk<TransferSourceReader>()

        val viewModel = ImageViewerViewModel(resolver(repository, reader))

        viewModel.uiState.test {
            assertEquals(MediaViewerUiState.Loading, awaitItem())
            viewModel.observe("missing")
            assertTrue(awaitItem() is MediaViewerUiState.Unavailable)
        }
    }

    @Test
    fun `observe surfaces Unavailable for a pre-accept request with no resolvable source`() = runTest {
        val repository = mockk<TransferRepository>()
        coEvery { repository.find("t1") } returns transfer(
            id = "t1",
            direction = TransferDirection.RECEIVE,
            sourceUri = null,
            stagingPath = null,
            destinationUri = null
        )
        val reader = mockk<TransferSourceReader>()

        val viewModel = ImageViewerViewModel(resolver(repository, reader))

        viewModel.uiState.test {
            assertEquals(MediaViewerUiState.Loading, awaitItem())
            viewModel.observe("t1")
            assertTrue(awaitItem() is MediaViewerUiState.Unavailable)
        }
    }
}
