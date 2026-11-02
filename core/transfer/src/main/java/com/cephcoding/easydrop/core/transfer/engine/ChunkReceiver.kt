package com.cephcoding.easydrop.core.transfer.engine

import com.cephcoding.easydrop.core.transfer.crypto.TransferHashing
import com.cephcoding.easydrop.core.transfer.crypto.toHex
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable
import java.io.RandomAccessFile

private const val COPY_BUFFER_SIZE = 64 * 1024

sealed interface ChunkWriteResult {
    data class Written(val digestHex: String) : ChunkWriteResult
    data object ChannelClosedEarly : ChunkWriteResult
}

/**
 * Writes one chunk's bytes to the staging file at an exact, pre-validated offset, never buffering
 * more than [COPY_BUFFER_SIZE] at a time. The caller (TransferRoutes) is responsible for the
 * offset/length/index validation *before* calling this — this class only ever seeks to the offset
 * it's given, it does not compute or re-derive it.
 *
 * Durability ordering: bytes are flushed and fsync'd (step 2) *before* this returns, so the only
 * safe moment for the caller to commit the Room row is after [writeChunk] completes — a crash
 * before that leaves bytes on disk that the DB doesn't know about yet, which TransferReconciler
 * resolves on next startup by truncating back to the last DB-committed offset.
 */
class ChunkReceiver {

    suspend fun writeChunk(
        stagingPath: String,
        offset: Long,
        expectedLength: Long,
        channel: ByteReadChannel
    ): ChunkWriteResult {
        val digest = TransferHashing.newDigest()
        val buffer = ByteArray(COPY_BUFFER_SIZE)

        RandomAccessFile(stagingPath, "rw").use { file ->
            file.seek(offset)
            var remaining = expectedLength
            while (remaining > 0) {
                val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                val read = channel.readAvailable(buffer, 0, toRead)
                if (read <= 0) return ChunkWriteResult.ChannelClosedEarly
                file.write(buffer, 0, read)
                digest.update(buffer, 0, read)
                remaining -= read
            }
            file.fd.sync()
        }

        return ChunkWriteResult.Written(digest.digest().toHex())
    }
}
