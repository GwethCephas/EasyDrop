package com.cephcoding.easydrop.core.transfer.io

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.cephcoding.easydrop.core.transfer.crypto.TransferHashing
import com.cephcoding.easydrop.core.transfer.crypto.toHex
import java.io.InputStream

data class SourceFileMetadata(val displayName: String?, val sizeBytes: Long?, val mimeType: String)

/**
 * Thin Android-specific seam over SAF content URIs — kept intentionally minimal so the actual
 * streaming/hashing logic in [com.cephcoding.easydrop.core.transfer.engine.ChunkSender] and
 * [TransferHashing] stays plain-JVM and unit-testable without Robolectric or a device.
 */
interface TransferSourceReader {
    fun openStream(sourceUri: String, skipBytes: Long = 0L): InputStream
    fun metadata(sourceUri: String): SourceFileMetadata
    fun sha256(sourceUri: String): String
    fun takePersistableReadPermission(sourceUri: String)
    fun isReadable(sourceUri: String): Boolean
}

class ContentResolverTransferSourceReader(private val context: Context) : TransferSourceReader {

    private val copyBufferSize = 64 * 1024

    override fun openStream(sourceUri: String, skipBytes: Long): InputStream {
        val stream = context.contentResolver.openInputStream(Uri.parse(sourceUri))
            ?: error("Unable to open $sourceUri")
        if (skipBytes > 0) {
            var remaining = skipBytes
            while (remaining > 0) {
                val skipped = stream.skip(remaining)
                if (skipped <= 0) break
                remaining -= skipped
            }
        }
        return stream
    }

    override fun metadata(sourceUri: String): SourceFileMetadata {
        val uri = Uri.parse(sourceUri)
        var displayName: String? = null
        var size: Long? = null
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (cursor.moveToFirst()) {
                if (nameIndex >= 0) displayName = cursor.getString(nameIndex)
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
            }
        }
        val mimeType = context.contentResolver.getType(uri) ?: "application/octet-stream"
        return SourceFileMetadata(displayName, size, mimeType)
    }

    override fun sha256(sourceUri: String): String {
        val digest = TransferHashing.newDigest()
        val buffer = ByteArray(copyBufferSize)
        openStream(sourceUri).use { stream ->
            while (true) {
                val read = stream.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toHex()
    }

    override fun takePersistableReadPermission(sourceUri: String) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                Uri.parse(sourceUri),
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
    }

    override fun isReadable(sourceUri: String): Boolean =
        runCatching { openStream(sourceUri).close() }.isSuccess
}
