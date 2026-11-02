package com.cephcoding.easydrop.core.transfer.crypto

import java.security.MessageDigest
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TransferHashingTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `sha256Hex of bytes matches a reference MessageDigest computation`() {
        val bytes = "hello easydrop".toByteArray(Charsets.UTF_8)
        val expected = MessageDigest.getInstance("SHA-256").digest(bytes).toHex()

        assertEquals(expected, TransferHashing.sha256Hex(bytes))
    }

    @Test
    fun `sha256HexOfFile matches a one-shot digest of the same bytes for a large file`() {
        val content = Random(seed = 42).nextBytes(12 * 1024 * 1024) // 12 MiB — larger than any internal buffer
        val file = tempFolder.newFile("large.bin")
        file.writeBytes(content)

        val streamed = TransferHashing.sha256HexOfFile(file)
        val oneShot = MessageDigest.getInstance("SHA-256").digest(content).toHex()

        assertEquals(oneShot, streamed)
    }

    @Test
    fun `sha256HexOfFile of an empty file matches the digest of an empty byte array`() {
        val file = tempFolder.newFile("empty.bin")

        val result = TransferHashing.sha256HexOfFile(file)
        val expected = MessageDigest.getInstance("SHA-256").digest(ByteArray(0)).toHex()

        assertEquals(expected, result)
        assertEquals(64, result.length)
    }
}
