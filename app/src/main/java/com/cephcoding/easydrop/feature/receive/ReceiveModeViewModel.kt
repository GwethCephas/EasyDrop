package com.cephcoding.easydrop.feature.receive

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cephcoding.easydrop.core.datastore.UserPreferencesRepository
import com.cephcoding.easydrop.core.network.connection.ReceivingState
import com.cephcoding.easydrop.core.network.connection.ResponderConnectionSession
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ReceiveModeViewModel(
    private val responderSession: ResponderConnectionSession,
    private val userPreferencesRepository: UserPreferencesRepository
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

    fun startReceiving() {
        viewModelScope.launch { responderSession.startReceiving() }
    }

    fun stopReceiving() {
        viewModelScope.launch { responderSession.stopReceiving() }
    }
}
