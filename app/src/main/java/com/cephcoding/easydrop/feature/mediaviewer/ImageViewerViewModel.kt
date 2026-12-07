package com.cephcoding.easydrop.feature.mediaviewer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cephcoding.easydrop.media.MediaSourceResolver
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@OptIn(ExperimentalCoroutinesApi::class)
class ImageViewerViewModel(
    private val resolver: MediaSourceResolver
) : ViewModel() {

    private val requestedTransferId = MutableStateFlow<String?>(null)

    val uiState: StateFlow<MediaViewerUiState> = requestedTransferId
        .filterNotNull()
        .map { transferId ->
            when (val result = resolver.resolve(transferId)) {
                is MediaSourceResolver.Result.Found -> MediaViewerUiState.Content(result.mediaSource, result.fileName)
                MediaSourceResolver.Result.Unavailable -> MediaViewerUiState.Unavailable("This media is no longer available")
            }
        }
        .catch { throwable -> emit(MediaViewerUiState.Unavailable(throwable.message ?: "Unable to load image")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MediaViewerUiState.Loading)

    fun observe(transferId: String) {
        requestedTransferId.value = transferId
    }
}
