package com.cephcoding.easydrop.feature.transfermanager

import com.cephcoding.easydrop.core.transfer.model.Transfer

sealed interface TransferManagerUiState {
    data object Loading : TransferManagerUiState
    data class Content(val transfers: List<Transfer>) : TransferManagerUiState
    data class Error(val message: String) : TransferManagerUiState
}
