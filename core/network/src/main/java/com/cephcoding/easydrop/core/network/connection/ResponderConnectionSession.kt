package com.cephcoding.easydrop.core.network.connection

import com.cephcoding.easydrop.core.datastore.UserPreferencesRepository
import com.cephcoding.easydrop.core.network.discovery.NsdServiceAdvertiser
import com.cephcoding.easydrop.core.network.model.EASYDROP_PROTOCOL_VERSION
import com.cephcoding.easydrop.core.network.model.PairedSession
import com.cephcoding.easydrop.core.network.pairing.PairingSessionStore
import com.cephcoding.easydrop.core.network.server.EasyDropServer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first

sealed interface ReceivingState {
    data object Idle : ReceivingState
    data object Starting : ReceivingState
    data object Discoverable : ReceivingState
    data class Paired(val session: PairedSession) : ReceivingState
    data class Failed(val message: String) : ReceivingState
}

class ResponderConnectionSession(
    private val userPreferencesRepository: UserPreferencesRepository,
    private val server: EasyDropServer,
    private val advertiser: NsdServiceAdvertiser,
    private val sessionStore: PairingSessionStore
) {
    private sealed interface Phase {
        data object Idle : Phase
        data object Starting : Phase
        data object Active : Phase
        data class Failed(val message: String) : Phase
    }

    private val mutablePhase = MutableStateFlow<Phase>(Phase.Idle)

    // Cold Flow, not StateFlow: the caller (a ViewModel) owns .stateIn(viewModelScope, ...), matching
    // the rest of this codebase's convention of repositories exposing Flow and ViewModels doing stateIn.
    val state: Flow<ReceivingState> = combine(mutablePhase, sessionStore.pairedSession) { phase, paired ->
        when (phase) {
            is Phase.Idle -> ReceivingState.Idle
            is Phase.Starting -> ReceivingState.Starting
            is Phase.Active -> if (paired != null) ReceivingState.Paired(paired) else ReceivingState.Discoverable
            is Phase.Failed -> ReceivingState.Failed(phase.message)
        }
    }

    val currentPin: StateFlow<String?> = sessionStore.currentPin

    private var receiving = false

    suspend fun startReceiving() {
        if (receiving) return
        mutablePhase.value = Phase.Starting
        runCatching {
            val identity = userPreferencesRepository.userPreferences.first()
            val port = server.start(identity.deviceId, identity.deviceDisplayName, EASYDROP_PROTOCOL_VERSION)
            advertiser.register(port, identity.deviceId, identity.deviceDisplayName)
        }.onSuccess {
            receiving = true
            mutablePhase.value = Phase.Active
        }.onFailure { throwable ->
            runCatching { server.stop() }
            receiving = false
            mutablePhase.value = Phase.Failed(throwable.message ?: "Unable to start receiving")
        }
    }

    suspend fun stopReceiving() {
        if (!receiving) return
        receiving = false
        advertiser.unregister()
        server.stop()
        sessionStore.reset()
        mutablePhase.value = Phase.Idle
    }
}
