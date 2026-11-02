package com.cephcoding.easydrop.feature.transfermanager

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cephcoding.easydrop.core.transfer.engine.TransferEngine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

class TransferManagerViewModel(
    private val transferEngine: TransferEngine
) : ViewModel() {

    val uiState: StateFlow<TransferManagerUiState> = transferEngine.transfers
        .map<_, TransferManagerUiState> { transfers ->
            TransferManagerUiState.Content(transfers.sortedByDescending { it.updatedAt })
        }
        .catch { throwable -> emit(TransferManagerUiState.Error(throwable.message ?: "Unable to load transfers")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TransferManagerUiState.Loading)

    /** Resumes a PAUSED transfer or retries an INTERRUPTED one — TransferEngine.resume() already branches on current state. */
    fun resume(transferId: String) {
        transferEngine.resume(transferId)
    }

    fun pause(transferId: String) {
        transferEngine.pause(transferId)
    }

    fun cancel(transferId: String) {
        transferEngine.cancel(transferId)
    }
}
