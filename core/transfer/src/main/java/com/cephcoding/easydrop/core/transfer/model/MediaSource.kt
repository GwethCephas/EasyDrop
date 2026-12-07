package com.cephcoding.easydrop.core.transfer.model

sealed interface MediaSource {
    data class ContentUri(val uri: String) : MediaSource
    data class LocalFile(val path: String) : MediaSource
    data class SavedUri(val uri: String) : MediaSource
    data object Unavailable : MediaSource
}

/**
 * Resolved purely from [Transfer]'s own fields, so it stays correct across the SEND/RECEIVE and
 * unsaved/saved lifecycle without depending on which field happened to be populated first — a
 * saved [Transfer.destinationUri] always wins over the staging file it was copied from.
 */
fun Transfer.resolveMediaSource(): MediaSource = when {
    direction == TransferDirection.SEND && sourceUri != null -> MediaSource.ContentUri(sourceUri)
    destinationUri != null -> MediaSource.SavedUri(destinationUri)
    stagingPath != null -> MediaSource.LocalFile(stagingPath)
    else -> MediaSource.Unavailable
}
