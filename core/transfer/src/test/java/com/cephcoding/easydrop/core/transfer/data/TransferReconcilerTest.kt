package com.cephcoding.easydrop.core.transfer.data

import com.cephcoding.easydrop.core.transfer.model.Transfer
import com.cephcoding.easydrop.core.transfer.model.TransferDirection
import com.cephcoding.easydrop.core.transfer.model.TransferMetadata
import com.cephcoding.easydrop.core.transfer.model.TransferState
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TransferReconcilerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val repository = FakeTransferRepository()
    private val reconciler = TransferReconciler(repository)

    private fun metadata(chunkSize: Int = 1024, size: Long = 10_240L) = TransferMetadata(
        fileName = "file.bin",
        sizeBytes = size,
        mimeType = "application/octet-stream",
        chunkSizeBytes = chunkSize,
        totalChunks = (size / chunkSize).toInt(),
        expectedSha256 = "a".repeat(64)
    )

    private fun transfer(
        id: String = "t1",
        direction: TransferDirection = TransferDirection.RECEIVE,
        state: TransferState = TransferState.TRANSFERRING,
        committedBytes: Long = 0L,
        stagingPath: String? = null
    ) = Transfer(
        transferId = id,
        peerDeviceId = "peer1",
        peerDeviceName = "Peer One",
        direction = direction,
        metadata = metadata(),
        state = state,
        committedBytes = committedBytes,
        sourceUri = if (direction == TransferDirection.SEND) "content://source" else null,
        stagingPath = stagingPath,
        destinationUri = null,
        failureReason = null,
        createdAt = 0L,
        updatedAt = 0L
    )

    @Test
    fun `receive transfer with extra unacknowledged bytes is truncated down to committed length and made ready to accept chunks again`() = runTest {
        val staging = tempFolder.newFile("t1.part")
        staging.writeBytes(ByteArray(5000)) // on-disk bytes from a chunk that was fsync'd but never DB-committed

        repository.seed(transfer(committedBytes = 4096L, stagingPath = staging.path))

        reconciler.reconcile()

        assertEquals(4096L, staging.length())
        // RECEIVE transfers carry straight through to TRANSFERRING once the staging file is known
        // consistent — nothing to drive and nothing for the user to re-approve, unlike SEND.
        assertEquals(TransferState.TRANSFERRING, repository.find("t1")!!.state)
    }

    @Test
    fun `receive transfer with fewer bytes on disk than committed clamps progress down, never up, and resumes`() = runTest {
        val staging = tempFolder.newFile("t1.part")
        staging.writeBytes(ByteArray(1024)) // DB over-claims relative to reality — must never happen given write ordering, but handled defensively

        repository.seed(transfer(committedBytes = 4096L, stagingPath = staging.path))

        reconciler.reconcile()

        assertEquals(listOf(Triple("t1", 1024L, 1)), repository.forceProgressCalls)
        assertEquals(TransferState.TRANSFERRING, repository.find("t1")!!.state)
    }

    @Test
    fun `receive transfer with matching committed bytes and file length is left untouched and resumes`() = runTest {
        val staging = tempFolder.newFile("t1.part")
        staging.writeBytes(ByteArray(4096))

        repository.seed(transfer(committedBytes = 4096L, stagingPath = staging.path))

        reconciler.reconcile()

        assertTrue(repository.forceProgressCalls.isEmpty())
        assertEquals(4096L, staging.length())
        assertEquals(TransferState.TRANSFERRING, repository.find("t1")!!.state)
    }

    @Test
    fun `receive transfer with missing staging file is failed, not interrupted`() = runTest {
        val missingPath = File(tempFolder.root, "does-not-exist.part").path
        repository.seed(transfer(committedBytes = 4096L, stagingPath = missingPath))

        reconciler.reconcile()

        val reconciled = repository.find("t1")!!
        assertEquals(TransferState.FAILED, reconciled.state)
        assertEquals("staging_missing", reconciled.failureReason)
    }

    @Test
    fun `receive transfer with null staging path is failed`() = runTest {
        repository.seed(transfer(committedBytes = 0L, stagingPath = null))

        reconciler.reconcile()

        assertEquals(TransferState.FAILED, repository.find("t1")!!.state)
    }

    @Test
    fun `send transfer never touches the filesystem and just becomes interrupted`() = runTest {
        repository.seed(transfer(direction = TransferDirection.SEND, state = TransferState.TRANSFERRING, committedBytes = 2048L))

        reconciler.reconcile()

        assertTrue(repository.forceProgressCalls.isEmpty())
        assertEquals(TransferState.INTERRUPTED, repository.find("t1")!!.state)
    }

    @Test
    fun `paused transfer becomes interrupted on restart`() = runTest {
        repository.seed(transfer(direction = TransferDirection.SEND, state = TransferState.PAUSED))

        reconciler.reconcile()

        assertEquals(TransferState.INTERRUPTED, repository.find("t1")!!.state)
    }

    @Test
    fun `queued transfer never touched anything so it is left queued, not interrupted`() = runTest {
        repository.seed(transfer(id = "queued", direction = TransferDirection.SEND, state = TransferState.QUEUED))

        reconciler.reconcile()

        assertEquals(TransferState.QUEUED, repository.find("queued")!!.state)
        assertTrue(repository.transitionCalls.isEmpty())
    }

    @Test
    fun `connecting and awaiting-acceptance transfers become interrupted since a pending exchange was in flight`() = runTest {
        repository.seed(transfer(id = "connecting", direction = TransferDirection.SEND, state = TransferState.CONNECTING))
        repository.seed(transfer(id = "awaiting", direction = TransferDirection.SEND, state = TransferState.AWAITING_ACCEPTANCE))

        reconciler.reconcile()

        assertEquals(TransferState.INTERRUPTED, repository.find("connecting")!!.state)
        assertEquals(TransferState.INTERRUPTED, repository.find("awaiting")!!.state)
    }

    @Test
    fun `verifying transfer is left untouched since all bytes are already on disk`() = runTest {
        val staging = tempFolder.newFile("t1.part")
        staging.writeBytes(ByteArray(10_240))
        repository.seed(transfer(state = TransferState.VERIFYING, committedBytes = 10_240L, stagingPath = staging.path))

        reconciler.reconcile()

        assertEquals(TransferState.VERIFYING, repository.find("t1")!!.state)
        assertTrue(repository.transitionCalls.isEmpty())
        assertEquals(10_240L, staging.length())
    }

    @Test
    fun `terminal transfers are never visited`() = runTest {
        repository.seed(transfer(id = "done", state = TransferState.COMPLETED))

        reconciler.reconcile()

        assertTrue(repository.transitionCalls.isEmpty())
    }

    @Test
    fun `already interrupted receive transfer still has its staging file reconciled and resumes`() = runTest {
        val staging = tempFolder.newFile("t1.part")
        staging.writeBytes(ByteArray(5000))

        repository.seed(transfer(state = TransferState.INTERRUPTED, committedBytes = 4096L, stagingPath = staging.path))

        reconciler.reconcile()

        assertEquals(4096L, staging.length())
        assertEquals(TransferState.TRANSFERRING, repository.find("t1")!!.state)
    }

    @Test
    fun `receive transfer recovery goes through INTERRUPTED and RETRYING on its way back to TRANSFERRING, same as an explicit resume would`() = runTest {
        val staging = tempFolder.newFile("t1.part")
        staging.writeBytes(ByteArray(4096))

        repository.seed(transfer(committedBytes = 4096L, stagingPath = staging.path))

        reconciler.reconcile()

        assertEquals(
            listOf("t1" to TransferState.INTERRUPTED, "t1" to TransferState.RETRYING, "t1" to TransferState.TRANSFERRING),
            repository.transitionCalls
        )
    }

    @Test
    fun `an un-accepted receive transfer is left INTERRUPTED, not silently resumed without the user's consent`() = runTest {
        repository.seed(transfer(id = "pending", state = TransferState.AWAITING_ACCEPTANCE))

        reconciler.reconcile()

        assertEquals(TransferState.INTERRUPTED, repository.find("pending")!!.state)
    }
}
