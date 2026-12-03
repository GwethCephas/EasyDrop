package com.cephcoding.easydrop.feature.home

import com.cephcoding.easydrop.core.transfer.model.Transfer

sealed interface HomeUiState {
    data object Loading : HomeUiState
    data class Content(
        val deviceDisplayName: String,
        val recentTransfers: List<Transfer>,
        val hasActiveTransfer: Boolean,
        val completedCount: Int,
        val totalBytesTransferred: Long
    ) : HomeUiState
    data class Error(val message: String) : HomeUiState
}
