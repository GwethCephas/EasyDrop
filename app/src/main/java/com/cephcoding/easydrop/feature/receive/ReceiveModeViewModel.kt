package com.cephcoding.easydrop.feature.receive

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cephcoding.easydrop.core.datastore.UserPreferencesRepository
import com.cephcoding.easydrop.core.network.connection.ReceivingState
import com.cephcoding.easydrop.core.network.connection.ResponderConnectionSession
import com.cephcoding.easydrop.core.transfer.engine.TransferEngine
import com.cephcoding.easydrop.core.transfer.model.IncomingTransferRequest
import com.cephcoding.easydrop.transfer.TransferForegroundService
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

// Lint's StaticFieldLeak check can't tell this is always the Application context (Koin's
// androidContext(), never an Activity) — holding it here is safe for the ViewModel's full lifetime.
@Suppress("StaticFieldLeak")
class ReceiveModeViewModel(
    private val responderSession: ResponderConnectionSession,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val transferEngine: TransferEngine,
    private val context: Context
) : ViewModel() {

    val uiState: StateFlow<ReceiveModeUiState> = combine(
        responderSession.state,
        responderSession.currentPin,
        userPreferencesRepository.userPreferences
    ) { receiving, pin, preferences ->
        when (receiving) {
            is ReceivingState.Idle -> ReceiveModeUiState.Idle
            is ReceivingState.Starting -> ReceiveModeUiState.Starting
            is ReceivingState.Discoverable -> ReceiveModeUiState.Discoverable(preferences.deviceDisplayName, pin)
            is ReceivingState.Paired -> ReceiveModeUiState.Paired(receiving.session.peerDeviceName)
            is ReceivingState.Failed -> ReceiveModeUiState.Failed(receiving.message)
        }
    }
        .catch { throwable -> emit(ReceiveModeUiState.Failed(throwable.message ?: "Unable to start receiving")) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ReceiveModeUiState.Idle
        )

    val incomingRequest: StateFlow<IncomingTransferRequest?> = transferEngine.incomingRequest
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun startReceiving() {
        viewModelScope.launch { responderSession.startReceiving() }
    }

    fun stopReceiving() {
        viewModelScope.launch { responderSession.stopReceiving() }
    }

    fun acceptIncoming(transferId: String) {
        ContextCompat.startForegroundService(context, Intent(context, TransferForegroundService::class.java))
        transferEngine.respondToIncoming(transferId, accepted = true)
    }

    fun rejectIncoming(transferId: String) {
        transferEngine.respondToIncoming(transferId, accepted = false)
    }
}
