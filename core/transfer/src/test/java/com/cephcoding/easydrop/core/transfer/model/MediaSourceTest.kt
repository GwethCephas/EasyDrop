package com.cephcoding.easydrop.core.transfer.model

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaSourceTest {

    private fun metadata() = TransferMetadata(
        fileName = "file.jpg",
        sizeBytes = 1024L,
        mimeType = "image/jpeg",
        chunkSizeBytes = 1024,
        totalChunks = 1,
        expectedSha256 = "a".repeat(64)
    )

    private fun transfer(
        direction: TransferDirection,
        sourceUri: String? = null,
        stagingPath: String? = null,
        destinationUri: String? = null
    ) = Transfer(
        transferId = "t1",
        peerDeviceId = "peer1",
        peerDeviceName = "Peer One",
        direction = direction,
        metadata = metadata(),
        state = TransferState.COMPLETED,
        committedBytes = 1024L,
        sourceUri = sourceUri,
        stagingPath = stagingPath,
        destinationUri = destinationUri,
        failureReason = null,
        createdAt = 0L,
        updatedAt = 0L
    )

    @Test
    fun `send transfer with sourceUri resolves to ContentUri`() {
        val result = transfer(direction = TransferDirection.SEND, sourceUri = "content://source").resolveMediaSource()
        assertEquals(MediaSource.ContentUri("content://source"), result)
    }

    @Test
    fun `send transfer without sourceUri resolves to Unavailable`() {
        val result = transfer(direction = TransferDirection.SEND, sourceUri = null).resolveMediaSource()
        assertEquals(MediaSource.Unavailable, result)
    }

    @Test
    fun `receive transfer with only stagingPath resolves to LocalFile`() {
        val result = transfer(direction = TransferDirection.RECEIVE, stagingPath = "/data/transfers/t1.part").resolveMediaSource()
        assertEquals(MediaSource.LocalFile("/data/transfers/t1.part"), result)
    }

    @Test
    fun `receive transfer with destinationUri resolves to SavedUri`() {
        val result = transfer(direction = TransferDirection.RECEIVE, destinationUri = "content://saved").resolveMediaSource()
        assertEquals(MediaSource.SavedUri("content://saved"), result)
    }

    @Test
    fun `receive transfer with both stagingPath and destinationUri prefers the saved copy`() {
        val result = transfer(
            direction = TransferDirection.RECEIVE,
            stagingPath = "/data/transfers/t1.part",
            destinationUri = "content://saved"
        ).resolveMediaSource()
        assertEquals(MediaSource.SavedUri("content://saved"), result)
    }

    @Test
    fun `receive transfer with no fields populated resolves to Unavailable`() {
        val result = transfer(direction = TransferDirection.RECEIVE).resolveMediaSource()
        assertEquals(MediaSource.Unavailable, result)
    }

    @Test
    fun `send transfer with a destinationUri still prefers sourceUri since direction is SEND`() {
        // Not a real-world case (destinationUri is RECEIVE-only in practice), but pins the precedence
        // order so SEND never accidentally reads a RECEIVE-only field.
        val result = transfer(
            direction = TransferDirection.SEND,
            sourceUri = "content://source",
            destinationUri = "content://saved"
        ).resolveMediaSource()
        assertEquals(MediaSource.ContentUri("content://source"), result)
    }
}
