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
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class VideoPlayerViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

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
        direction: TransferDirection = TransferDirection.RECEIVE,
        sourceUri: String? = null,
        stagingPath: String? = null,
        destinationUri: String? = null
    ) = Transfer(
        transferId = id, peerDeviceId = "peer", peerDeviceName = "Peer",
        direction = direction,
        metadata = TransferMetadata("clip.mp4", 1000L, "video/mp4", 10, 10, "a".repeat(64)),
        state = TransferState.COMPLETED, committedBytes = 1000L, sourceUri = sourceUri,
        stagingPath = stagingPath, destinationUri = destinationUri, failureReason = null, createdAt = 0L, updatedAt = 0L
    )

    private fun resolver(repository: TransferRepository, reader: TransferSourceReader) =
        MediaSourceResolver(repository, reader)

    @Test
    fun `observe surfaces Content for a completed unsaved receive transfer`() = runTest {
        val stagingFile = tempFolder.newFile("t1.part")
        val repository = mockk<TransferRepository>()
        coEvery { repository.find("t1") } returns transfer("t1", stagingPath = stagingFile.path)
        val reader = mockk<TransferSourceReader>()

        val viewModel = VideoPlayerViewModel(resolver(repository, reader))

        viewModel.uiState.test {
            assertEquals(MediaViewerUiState.Loading, awaitItem())
            viewModel.observe("t1")
            val state = awaitItem()
            assertTrue(state is MediaViewerUiState.Content)
            assertEquals(MediaSource.LocalFile(stagingFile.path), (state as MediaViewerUiState.Content).mediaSource)
        }
    }

    @Test
    fun `observe surfaces Unavailable when the staging file no longer exists`() = runTest {
        val repository = mockk<TransferRepository>()
        coEvery { repository.find("t1") } returns transfer("t1", stagingPath = "/nonexistent/t1.part")
        val reader = mockk<TransferSourceReader>()

        val viewModel = VideoPlayerViewModel(resolver(repository, reader))

        viewModel.uiState.test {
            assertEquals(MediaViewerUiState.Loading, awaitItem())
            viewModel.observe("t1")
            assertTrue(awaitItem() is MediaViewerUiState.Unavailable)
        }
    }

    @Test
    fun `observe surfaces Content for a saved receive transfer via its destinationUri`() = runTest {
        val stagingFile = tempFolder.newFile("t1.part")
        val repository = mockk<TransferRepository>()
        coEvery { repository.find("t1") } returns transfer(
            "t1",
            stagingPath = stagingFile.path,
            destinationUri = "content://saved"
        )
        val reader = mockk<TransferSourceReader>()
        every { reader.isReadable("content://saved") } returns true

        val viewModel = VideoPlayerViewModel(resolver(repository, reader))

        viewModel.uiState.test {
            assertEquals(MediaViewerUiState.Loading, awaitItem())
            viewModel.observe("t1")
            val state = awaitItem()
            assertTrue(state is MediaViewerUiState.Content)
            assertEquals(MediaSource.SavedUri("content://saved"), (state as MediaViewerUiState.Content).mediaSource)
        }
    }
}
