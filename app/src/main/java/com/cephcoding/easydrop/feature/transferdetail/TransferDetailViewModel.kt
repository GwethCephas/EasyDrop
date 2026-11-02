package com.cephcoding.easydrop.feature.transferdetail

import android.content.Context
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cephcoding.easydrop.core.transfer.data.TransferRepository
import com.cephcoding.easydrop.core.transfer.engine.TransferEngine
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Lint's StaticFieldLeak check can't tell this is always the Application context (Koin's
// androidContext(), never an Activity) — holding it here is safe for the ViewModel's full lifetime.
@Suppress("StaticFieldLeak")
@OptIn(ExperimentalCoroutinesApi::class)
class TransferDetailViewModel(
    private val transferEngine: TransferEngine,
    private val transferRepository: TransferRepository,
    private val context: Context
) : ViewModel() {

    private val requestedTransferId = MutableStateFlow<String?>(null)

    val uiState: StateFlow<TransferDetailUiState> = requestedTransferId
        .flatMapLatest { id ->
            if (id == null) {
                flowOf(TransferDetailUiState.Loading)
            } else {
                transferEngine.transfers.map<_, TransferDetailUiState> { list ->
                    list.firstOrNull { it.transferId == id }
                        ?.let { TransferDetailUiState.Content(it) }
                        ?: TransferDetailUiState.Error("Transfer not found")
                }
            }
        }
        .catch { throwable -> emit(TransferDetailUiState.Error(throwable.message ?: "Unable to load transfer")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TransferDetailUiState.Loading)

    fun observe(transferId: String) {
        requestedTransferId.value = transferId
    }

    fun resume(transferId: String) = transferEngine.resume(transferId)
    fun pause(transferId: String) = transferEngine.pause(transferId)
    fun cancel(transferId: String) = transferEngine.cancel(transferId)

    fun saveToDestination(transferId: String, stagingPath: String, destinationUri: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(destinationUri.toUri())?.use { output ->
                    File(stagingPath).inputStream().use { input -> input.copyTo(output) }
                }
            }
            transferRepository.updateDestinationUri(transferId, destinationUri)
        }
    }
}
