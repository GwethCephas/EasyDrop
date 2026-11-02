package com.cephcoding.easydrop.core.transfer.engine

import com.cephcoding.easydrop.core.transfer.crypto.TransferHashing
import com.cephcoding.easydrop.core.transfer.crypto.toHex
import io.ktor.utils.io.ByteReadChannel
import java.io.RandomAccessFile
import kotlin.random.Random
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ChunkReceiverTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val receiver = ChunkReceiver()

    @Test
    fun `writes bytes at the exact given offset and reports a matching digest`() = runTest {
        val file = tempFolder.newFile("staging.part")
        RandomAccessFile(file, "rw").use { it.setLength(20) } // pre-size as the route layer would

        val payload = byteArrayOf(1, 2, 3, 4, 5)
        val result = receiver.writeChunk(file.path, offset = 10L, expectedLength = 5L, ByteReadChannel(payload))

        assertTrue(result is ChunkWriteResult.Written)
        val expectedDigest = TransferHashing.newDigest().digest(payload).toHex()
        assertEquals(expectedDigest, (result as ChunkWriteResult.Written).digestHex)

        val onDisk = ByteArray(5)
        RandomAccessFile(file, "r").use { it.seek(10L); it.readFully(onDisk) }
        assertEquals(payload.toList(), onDisk.toList())
    }

    @Test
    fun `writing at a non-zero offset never touches the preceding bytes`() = runTest {
        val file = tempFolder.newFile("staging.part")
        val original = ByteArray(10) { it.toByte() }
        file.writeBytes(original)

        receiver.writeChunk(file.path, offset = 10L, expectedLength = 4L, ByteReadChannel(byteArrayOf(9, 9, 9, 9)))

        val untouchedPrefix = ByteArray(10)
        RandomAccessFile(file, "r").use { it.seek(0); it.readFully(untouchedPrefix) }
        assertEquals(original.toList(), untouchedPrefix.toList())
    }

    @Test
    fun `channel that closes before the declared length is reported, not silently accepted`() = runTest {
        val file = tempFolder.newFile("staging.part")
        RandomAccessFile(file, "rw").use { it.setLength(20) }

        // Declares 100 bytes but the channel only ever has 5 — simulates a dropped connection mid-chunk.
        val result = receiver.writeChunk(file.path, offset = 0L, expectedLength = 100L, ByteReadChannel(byteArrayOf(1, 2, 3, 4, 5)))

        assertTrue(result is ChunkWriteResult.ChannelClosedEarly)
    }

    @Test
    fun `handles a chunk larger than the internal copy buffer correctly`() = runTest {
        val file = tempFolder.newFile("staging.part")
        val payload = Random(seed = 7).nextBytes(300 * 1024) // well over the 64 KiB internal buffer
        RandomAccessFile(file, "rw").use { it.setLength(payload.size.toLong()) }

        val result = receiver.writeChunk(file.path, offset = 0L, expectedLength = payload.size.toLong(), ByteReadChannel(payload))

        assertTrue(result is ChunkWriteResult.Written)
        val expectedDigest = TransferHashing.newDigest().digest(payload).toHex()
        assertEquals(expectedDigest, (result as ChunkWriteResult.Written).digestHex)
        assertEquals(payload.toList(), file.readBytes().toList())
    }
}
