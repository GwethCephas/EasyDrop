package com.cephcoding.easydrop.feature.fileselection

import android.content.Context
import app.cash.turbine.test
import com.cephcoding.easydrop.R
import com.cephcoding.easydrop.core.transfer.engine.TransferEngine
import com.cephcoding.easydrop.core.transfer.io.SourceFileMetadata
import com.cephcoding.easydrop.core.transfer.io.TransferSourceReader
import com.cephcoding.easydrop.core.transfer.model.Transfer
import com.cephcoding.easydrop.core.transfer.model.TransferDirection
import com.cephcoding.easydrop.core.transfer.model.TransferMetadata
import com.cephcoding.easydrop.core.transfer.model.TransferState
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FileSelectionViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeSourceReader(private val metadataByUri: Map<String, SourceFileMetadata>) : TransferSourceReader {
        val persistedPermissions = mutableListOf<String>()
        override fun openStream(sourceUri: String, skipBytes: Long): InputStream = error("Not used in this test")
        override fun metadata(sourceUri: String): SourceFileMetadata = metadataByUri.getValue(sourceUri)
        override fun sha256(sourceUri: String): String = "hash"
        override fun takePersistableReadPermission(sourceUri: String) {
            persistedPermissions += sourceUri
        }
        override fun isReadable(sourceUri: String): Boolean = true
    }

    private fun context(): Context {
        val ctx = mockk<Context>(relaxed = true)
        every { ctx.getString(R.string.file_selection_size_error) } returns "size error"
        every { ctx.getString(R.string.file_selection_peer_session_error) } returns "peer session error"
        return ctx
    }

    @Test
    fun `addFiles with known size adds a file and takes persistable permission`() = runTest {
        val reader = FakeSourceReader(mapOf("content://a" to SourceFileMetadata("photo.jpg", 2048L, "image/jpeg")))
        val viewModel = FileSelectionViewModel(mockk<TransferEngine>(), reader, context())

        viewModel.addFiles(listOf("content://a"))

        viewModel.uiState.test {
            val state = awaitItem()
            assertEquals(1, state.files.size)
            assertEquals("photo.jpg", state.files.first().displayName)
            assertEquals(2048L, state.files.first().sizeBytes)
        }
        assertEquals(listOf("content://a"), reader.persistedPermissions)
    }

    @Test
    fun `addFiles with unknown size is skipped and surfaces an error`() = runTest {
        val reader = FakeSourceReader(mapOf("content://a" to SourceFileMetadata("mystery", null, "application/octet-stream")))
        val viewModel = FileSelectionViewModel(mockk<TransferEngine>(), reader, context())

        viewModel.addFiles(listOf("content://a"))

        viewModel.uiState.test {
            val state = awaitItem()
            assertTrue(state.files.isEmpty())
            assertEquals("size error", state.errorMessage)
        }
    }

    @Test
    fun `removeFile drops the matching entry`() = runTest {
        val reader = FakeSourceReader(mapOf("content://a" to SourceFileMetadata("a.jpg", 10L, "image/jpeg")))
        val viewModel = FileSelectionViewModel(mockk<TransferEngine>(), reader, context())
        viewModel.addFiles(listOf("content://a"))

        viewModel.removeFile("content://a")

        viewModel.uiState.test {
            assertTrue(awaitItem().files.isEmpty())
        }
    }

    @Test
    fun `send queues every selected file and marks sendCompleted on success`() = runTest {
        val reader = FakeSourceReader(mapOf("content://a" to SourceFileMetadata("a.jpg", 10L, "image/jpeg")))
        val engine = mockk<TransferEngine>()
        val dummyTransfer = Transfer(
            transferId = "t1", peerDeviceId = "peer", peerDeviceName = "Peer",
            direction = TransferDirection.SEND,
            metadata = TransferMetadata("a.jpg", 10L, "image/jpeg", 1024, 1, "a".repeat(64)),
            state = TransferState.QUEUED, committedBytes = 0L, sourceUri = "content://a",
            stagingPath = null, destinationUri = null, failureReason = null, createdAt = 0L, updatedAt = 0L
        )
        coEvery { engine.enqueueSend("session-1", "content://a", "a.jpg", 10L, "image/jpeg") } returns dummyTransfer

        val viewModel = FileSelectionViewModel(engine, reader, context())
        viewModel.addFiles(listOf("content://a"))

        viewModel.send("session-1")
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.uiState.test {
            val state = awaitItem()
            assertTrue(state.sendCompleted)
            assertNull(state.errorMessage)
        }
    }

    @Test
    fun `send surfaces an error when the peer session cannot be found`() = runTest {
        val reader = FakeSourceReader(mapOf("content://a" to SourceFileMetadata("a.jpg", 10L, "image/jpeg")))
        val engine = mockk<TransferEngine>()
        coEvery { engine.enqueueSend(any(), any(), any(), any(), any()) } returns null

        val viewModel = FileSelectionViewModel(engine, reader, context())
        viewModel.addFiles(listOf("content://a"))

        viewModel.send("missing-session")
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.uiState.test {
            val state = awaitItem()
            assertTrue(!state.sendCompleted)
            assertEquals("peer session error", state.errorMessage)
        }
    }
}
