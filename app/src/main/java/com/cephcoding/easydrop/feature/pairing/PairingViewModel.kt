package com.cephcoding.easydrop.feature.pairing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cephcoding.easydrop.core.datastore.UserPreferencesRepository
import com.cephcoding.easydrop.core.network.connection.InitiatorConnectionSession
import com.cephcoding.easydrop.core.network.model.ConnectionState
import com.cephcoding.easydrop.core.network.model.ConnectionTarget
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class PairingViewModel(
    private val connectionSession: InitiatorConnectionSession,
    private val userPreferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private var remoteDisplayName: String = ""

    val uiState: StateFlow<PairingUiState> = connectionSession.state
        .map { state ->
            when (state) {
                is ConnectionState.Disconnected,
                is ConnectionState.Connecting,
                is ConnectionState.Disconnecting -> PairingUiState.Connecting

                is ConnectionState.AwaitingPairing -> PairingUiState.AwaitingPin(remoteDisplayName)
                is ConnectionState.Authenticating -> PairingUiState.Authenticating
                is ConnectionState.Connected ->
                    PairingUiState.Connected(state.session.peerDeviceName.ifBlank { remoteDisplayName })

                is ConnectionState.Failed -> PairingUiState.Failed(state.message)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PairingUiState.Connecting)

    fun connect(host: String, port: Int, knownDeviceName: String?) {
        remoteDisplayName = knownDeviceName ?: "$host:$port"
        viewModelScope.launch {
            val identity = userPreferencesRepository.userPreferences.first()
            connectionSession.begin(
                ConnectionTarget(host = host, port = port, deviceName = knownDeviceName),
                identity.deviceId,
                identity.deviceDisplayName
            )
        }
    }

    fun submitPin(pin: String) {
        viewModelScope.launch { connectionSession.submitPin(pin) }
    }

    fun retry() {
        viewModelScope.launch { connectionSession.retry() }
    }
}
