package com.cephcoding.easydrop.core.transfer.crypto

import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

private const val COPY_BUFFER_SIZE = 64 * 1024

fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

object TransferHashing {

    fun sha256Hex(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).toHex()

    fun sha256Hex(text: String): String = sha256Hex(text.toByteArray(Charsets.UTF_8))

    fun newDigest(): MessageDigest = MessageDigest.getInstance("SHA-256")

    /** Streams the whole file through a bounded buffer — never loads it into memory, however large. */
    fun sha256HexOfFile(file: File): String {
        val digest = newDigest()
        val buffer = ByteArray(COPY_BUFFER_SIZE)
        FileInputStream(file).use { stream ->
            while (true) {
                val read = stream.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toHex()
    }
}
