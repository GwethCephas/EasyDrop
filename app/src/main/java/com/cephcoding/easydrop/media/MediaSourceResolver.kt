package com.cephcoding.easydrop.media

import com.cephcoding.easydrop.core.transfer.data.TransferRepository
import com.cephcoding.easydrop.core.transfer.io.TransferSourceReader
import com.cephcoding.easydrop.core.transfer.model.MediaSource
import com.cephcoding.easydrop.core.transfer.model.resolveMediaSource
import java.io.File

/** Shared by the image viewer and video player — both need the same "find the transfer, resolve its
 * source, confirm it's still reachable" sequence before they can render anything. */
class MediaSourceResolver(
    private val transferRepository: TransferRepository,
    private val sourceReader: TransferSourceReader
) {
    sealed interface Result {
        data class Found(val mediaSource: MediaSource, val fileName: String) : Result
        data object Unavailable : Result
    }

    suspend fun resolve(transferId: String): Result {
        val transfer = transferRepository.find(transferId) ?: return Result.Unavailable
        val source = transfer.resolveMediaSource()
        val reachable = when (source) {
            is MediaSource.ContentUri -> sourceReader.isReadable(source.uri)
            is MediaSource.SavedUri -> sourceReader.isReadable(source.uri)
            is MediaSource.LocalFile -> File(source.path).exists()
            MediaSource.Unavailable -> false
        }
        return if (reachable) {
            Result.Found(source, transfer.metadata.fileName)
        } else {
            Result.Unavailable
        }
    }
}
