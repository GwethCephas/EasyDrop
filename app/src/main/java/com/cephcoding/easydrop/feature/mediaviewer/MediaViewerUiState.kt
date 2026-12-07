package com.cephcoding.easydrop.feature.mediaviewer

import com.cephcoding.easydrop.core.transfer.model.MediaSource

/** Shared by [ImageViewerViewModel] and [VideoPlayerViewModel] — both resolve the same way via
 * [com.cephcoding.easydrop.media.MediaSourceResolver] before rendering anything. */
sealed interface MediaViewerUiState {
    data object Loading : MediaViewerUiState
    data class Content(val mediaSource: MediaSource, val fileName: String) : MediaViewerUiState
    data class Unavailable(val message: String) : MediaViewerUiState
}
