package com.cephcoding.easydrop.feature.transferdetail

import com.cephcoding.easydrop.core.transfer.model.Transfer

sealed interface TransferDetailUiState {
    data object Loading : TransferDetailUiState
    data class Content(val transfer: Transfer) : TransferDetailUiState
    data class Error(val message: String) : TransferDetailUiState
}
