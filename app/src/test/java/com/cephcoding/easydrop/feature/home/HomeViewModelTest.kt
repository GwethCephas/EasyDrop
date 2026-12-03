package com.cephcoding.easydrop.feature.home

import app.cash.turbine.test
import com.cephcoding.easydrop.core.datastore.UserPreferences
import com.cephcoding.easydrop.core.datastore.UserPreferencesRepository
import com.cephcoding.easydrop.core.transfer.data.TransferRepository
import com.cephcoding.easydrop.core.transfer.model.PeerBinding
import com.cephcoding.easydrop.core.transfer.model.PeerSession
import com.cephcoding.easydrop.core.transfer.model.Transfer
import com.cephcoding.easydrop.core.transfer.model.TransferDirection
import com.cephcoding.easydrop.core.transfer.model.TransferMetadata
import com.cephcoding.easydrop.core.transfer.model.TransferState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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
class HomeViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `uiState emits Content with empty activity once both flows emit`() = runTest {
        val preferencesRepository = FakeUserPreferencesRepository(
            flow { emit(UserPreferences(deviceId = "test-device-id", deviceDisplayName = "Test Device")) }
        )
        val transferRepository = FakeTransferRepository(MutableStateFlow(emptyList()))
        val viewModel = HomeViewModel(preferencesRepository, transferRepository)

        viewModel.uiState.test {
            assertEquals(HomeUiState.Loading, awaitItem())
            assertEquals(
                HomeUiState.Content(
                    deviceDisplayName = "Test Device",
                    recentTransfers = emptyList(),
                    hasActiveTransfer = false,
                    completedCount = 0,
                    totalBytesTransferred = 0L
                ),
                awaitItem()
            )
        }
    }

    @Test
    fun `uiState derives activity stats and ordering from transfers`() = runTest {
        val preferencesRepository = FakeUserPreferencesRepository(
            flow { emit(UserPreferences(deviceId = "test-device-id", deviceDisplayName = "Test Device")) }
        )
        val completedOld = fakeTransfer(id = "old-completed", state = TransferState.COMPLETED, committedBytes = 100L, updatedAt = 1L)
        val completedNew = fakeTransfer(id = "new-completed", state = TransferState.COMPLETED, committedBytes = 200L, updatedAt = 3L)
        val active = fakeTransfer(id = "active", state = TransferState.TRANSFERRING, committedBytes = 50L, updatedAt = 2L)
        val transferRepository = FakeTransferRepository(MutableStateFlow(listOf(completedOld, completedNew, active)))
        val viewModel = HomeViewModel(preferencesRepository, transferRepository)

        viewModel.uiState.test {
            assertEquals(HomeUiState.Loading, awaitItem())
            val content = awaitItem() as HomeUiState.Content
            assertEquals(listOf(completedNew, active, completedOld), content.recentTransfers)
            assertTrue(content.hasActiveTransfer)
            assertEquals(2, content.completedCount)
            assertEquals(300L, content.totalBytesTransferred)
        }
    }

    @Test
    fun `uiState emits Error when the preferences flow fails`() = runTest {
        val preferencesRepository = FakeUserPreferencesRepository(
            flow { throw IllegalStateException("boom") }
        )
        val transferRepository = FakeTransferRepository(MutableStateFlow(emptyList()))
        val viewModel = HomeViewModel(preferencesRepository, transferRepository)

        viewModel.uiState.test {
            assertEquals(HomeUiState.Loading, awaitItem())
            val errorState = awaitItem()
            assertTrue(errorState is HomeUiState.Error)
        }
    }

    private fun fakeTransfer(
        id: String,
        state: TransferState,
        committedBytes: Long,
        updatedAt: Long
    ) = Transfer(
        transferId = id,
        peerDeviceId = "peer-id",
        peerDeviceName = "Peer Device",
        direction = TransferDirection.SEND,
        metadata = TransferMetadata(
            fileName = "file-$id.txt",
            sizeBytes = committedBytes,
            mimeType = "text/plain",
            chunkSizeBytes = 1024,
            totalChunks = 1,
            expectedSha256 = "hash"
        ),
        state = state,
        committedBytes = committedBytes,
        sourceUri = null,
        stagingPath = null,
        destinationUri = null,
        failureReason = null,
        createdAt = updatedAt,
        updatedAt = updatedAt
    )

    private class FakeUserPreferencesRepository(
        override val userPreferences: Flow<UserPreferences>
    ) : UserPreferencesRepository {
        override suspend fun setDeviceDisplayName(name: String) {
            error("Not used in this test")
        }
    }

    private class FakeTransferRepository(
        private val transfers: MutableStateFlow<List<Transfer>>
    ) : TransferRepository {
        override fun observeActive() = transfers
        override fun observeAll() = transfers
        override suspend fun find(transferId: String): Transfer? = error("Not used in this test")
        override suspend fun insert(transfer: Transfer) = error("Not used in this test")
        override suspend fun commitChunk(transferId: String, committedBytes: Long, committedChunkCount: Int) =
            error("Not used in this test")
        override suspend fun transitionState(transferId: String, next: TransferState, failureReason: String?) =
            error("Not used in this test")
        override suspend fun updateDestinationUri(transferId: String, destinationUri: String) =
            error("Not used in this test")
        override suspend fun forceProgress(transferId: String, committedBytes: Long, committedChunkCount: Int) =
            error("Not used in this test")
        override suspend fun upsertPeerBinding(binding: PeerBinding) = error("Not used in this test")
        override suspend fun findPeerBinding(peerDeviceId: String): PeerBinding? = error("Not used in this test")
        override suspend fun findPeerBindingByTokenHash(tokenHash: String): PeerBinding? = error("Not used in this test")
        override suspend fun upsertPeerSession(session: PeerSession) = error("Not used in this test")
        override suspend fun findPeerSession(sessionId: String): PeerSession? = error("Not used in this test")
        override suspend fun findLatestPeerSessionForDevice(peerDeviceId: String): PeerSession? =
            error("Not used in this test")
    }
}
