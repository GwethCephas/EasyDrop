package com.cephcoding.easydrop.feature.fileselection

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cephcoding.easydrop.R
import com.cephcoding.easydrop.core.transfer.engine.TransferEngine
import com.cephcoding.easydrop.core.transfer.io.TransferSourceReader
import com.cephcoding.easydrop.transfer.TransferForegroundService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Lint's StaticFieldLeak check can't tell this is always the Application context (Koin's
// androidContext(), never an Activity) — holding it here is safe for the ViewModel's full lifetime.
@Suppress("StaticFieldLeak")
class FileSelectionViewModel(
    private val transferEngine: TransferEngine,
    private val sourceReader: TransferSourceReader,
    private val context: Context
) : ViewModel() {

    private val mutableUiState = MutableStateFlow(FileSelectionUiState())
    val uiState: StateFlow<FileSelectionUiState> = mutableUiState.asStateFlow()

    fun addFiles(uris: List<String>) {
        val added = mutableListOf<SelectedFile>()
        var sizeUnknown = false

        for (uri in uris) {
            val metadata = sourceReader.metadata(uri)
            val sizeBytes = metadata.sizeBytes
            if (sizeBytes == null) {
                sizeUnknown = true
                continue
            }
            sourceReader.takePersistableReadPermission(uri)
            added += SelectedFile(
                uri = uri,
                displayName = metadata.displayName ?: uri.substringAfterLast('/'),
                sizeBytes = sizeBytes,
                mimeType = metadata.mimeType
            )
        }

        mutableUiState.update { current ->
            current.copy(
                files = current.files + added,
                errorMessage = if (sizeUnknown) context.getString(R.string.file_selection_size_error) else current.errorMessage
            )
        }
    }

    fun removeFile(uri: String) {
        mutableUiState.update { it.copy(files = it.files.filterNot { file -> file.uri == uri }) }
    }

    fun send(sessionId: String) {
        if (!mutableUiState.value.canSend) return
        viewModelScope.launch {
            mutableUiState.update { it.copy(isSending = true, errorMessage = null) }
            val files = mutableUiState.value.files
            var allQueued = true
            for (file in files) {
                val transfer = transferEngine.enqueueSend(sessionId, file.uri, file.displayName, file.sizeBytes, file.mimeType)
                if (transfer == null) allQueued = false
            }
            if (allQueued) {
                ContextCompat.startForegroundService(context, Intent(context, TransferForegroundService::class.java))
                mutableUiState.update { it.copy(isSending = false, sendCompleted = true) }
            } else {
                mutableUiState.update {
                    it.copy(isSending = false, errorMessage = context.getString(R.string.file_selection_peer_session_error))
                }
            }
        }
    }
}
