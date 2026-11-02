package com.cephcoding.easydrop.feature.fileselection

data class SelectedFile(
    val uri: String,
    val displayName: String,
    val sizeBytes: Long,
    val mimeType: String
)

data class FileSelectionUiState(
    val files: List<SelectedFile> = emptyList(),
    val isSending: Boolean = false,
    val sendCompleted: Boolean = false,
    val errorMessage: String? = null
) {
    val canSend: Boolean get() = files.isNotEmpty() && !isSending
}
