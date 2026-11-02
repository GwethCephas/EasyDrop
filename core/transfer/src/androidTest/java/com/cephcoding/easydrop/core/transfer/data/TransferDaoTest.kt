package com.cephcoding.easydrop.core.transfer.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.cash.turbine.test
import com.cephcoding.easydrop.core.transfer.model.TransferState
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TransferDaoTest {

    private lateinit var database: EasyDropDatabase
    private lateinit var dao: TransferDao

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        database = Room.inMemoryDatabaseBuilder(context, EasyDropDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = database.transferDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun entity(
        id: String = "t1",
        state: String = "TRANSFERRING",
        committedBytes: Long = 0L
    ) = TransferEntity(
        transferId = id,
        peerDeviceId = "peer1",
        peerDeviceName = "Peer One",
        direction = "RECEIVE",
        fileName = "photo.jpg",
        sizeBytes = 1_000_000L,
        mimeType = "image/jpeg",
        chunkSizeBytes = 1024,
        totalChunks = 977,
        expectedSha256 = "a".repeat(64),
        state = state,
        committedBytes = committedBytes,
        committedChunkCount = 0,
        sourceUri = null,
        stagingPath = "/staging/$id.part",
        destinationUri = null,
        failureReason = null,
        createdAt = 1000L,
        updatedAt = 1000L
    )

    @Test
    fun insertAndFindRoundTrips() = runTest {
        dao.insert(entity())
        val found = dao.find("t1")
        assertNotNull(found)
        assertEquals("photo.jpg", found!!.fileName)
    }

    @Test
    fun commitChunkSucceedsWhileTransferring() = runTest {
        dao.insert(entity(state = "TRANSFERRING"))
        val committed = dao.commitChunk("t1", 2048L, 2, now = 2000L)
        assertTrue(committed)
        val updated = dao.find("t1")!!
        assertEquals(2048L, updated.committedBytes)
        assertEquals(2, updated.committedChunkCount)
        assertEquals(2000L, updated.updatedAt)
    }

    @Test
    fun commitChunkFailsWhenNotTransferring() = runTest {
        dao.insert(entity(state = "PAUSED"))
        val committed = dao.commitChunk("t1", 2048L, 2, now = 2000L)
        assertFalse(committed)
        val unchanged = dao.find("t1")!!
        assertEquals(0L, unchanged.committedBytes)
    }

    @Test
    fun commitChunkFailsForUnknownTransfer() = runTest {
        val committed = dao.commitChunk("missing", 1L, 1, now = 1L)
        assertFalse(committed)
    }

    @Test
    fun transitionStateSucceedsForLegalEdge() = runTest {
        dao.insert(entity(state = "TRANSFERRING"))
        val ok = dao.transitionState("t1", TransferState.PAUSED, null, now = 3000L)
        assertTrue(ok)
        val updated = dao.find("t1")!!
        assertEquals("PAUSED", updated.state)
    }

    @Test
    fun transitionStateRejectsIllegalEdge() = runTest {
        dao.insert(entity(state = "CANCELLED"))
        val ok = dao.transitionState("t1", TransferState.COMPLETED, null, now = 3000L)
        assertFalse(ok)
        val unchanged = dao.find("t1")!!
        assertEquals("CANCELLED", unchanged.state)
    }

    @Test
    fun transitionStateRecordsFailureReason() = runTest {
        dao.insert(entity(state = "VERIFYING"))
        dao.transitionState("t1", TransferState.FAILED, "checksum_mismatch", now = 4000L)
        val updated = dao.find("t1")!!
        assertEquals("FAILED", updated.state)
        assertEquals("checksum_mismatch", updated.failureReason)
    }

    @Test
    fun observeActiveExcludesTerminalStates() = runTest {
        dao.insert(entity(id = "active", state = "TRANSFERRING"))
        dao.insert(entity(id = "done", state = "COMPLETED"))
        dao.insert(entity(id = "failed", state = "FAILED"))
        dao.insert(entity(id = "cancelled", state = "CANCELLED"))

        dao.observeActive().test {
            val snapshot = awaitItem()
            assertEquals(1, snapshot.size)
            assertEquals("active", snapshot.first().transferId)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun peerBindingUpsertAndLookupByDeviceIdAndTokenHash() = runTest {
        val binding = PeerBindingEntity(
            peerDeviceId = "peer1",
            peerDeviceName = "Peer One",
            sessionId = "session-1",
            tokenHash = "hash-abc",
            establishedAt = 5000L
        )
        dao.upsertPeerBinding(binding)

        assertEquals(binding, dao.findPeerBinding("peer1"))
        assertEquals(binding, dao.findPeerBindingByTokenHash("hash-abc"))
        assertNull(dao.findPeerBinding("unknown-peer"))
    }

    @Test
    fun peerBindingUpsertReplacesExistingRowForSamePeer() = runTest {
        dao.upsertPeerBinding(
            PeerBindingEntity("peer1", "Peer One", "session-1", "hash-1", 1000L)
        )
        dao.upsertPeerBinding(
            PeerBindingEntity("peer1", "Peer One Renamed", "session-2", "hash-2", 2000L)
        )

        val binding = dao.findPeerBinding("peer1")!!
        assertEquals("session-2", binding.sessionId)
        assertEquals("hash-2", binding.tokenHash)
        assertNull(dao.findPeerBindingByTokenHash("hash-1"))
    }
}
