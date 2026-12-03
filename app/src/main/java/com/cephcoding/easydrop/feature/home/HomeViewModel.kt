package com.cephcoding.easydrop.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cephcoding.easydrop.core.datastore.UserPreferences
import com.cephcoding.easydrop.core.datastore.UserPreferencesRepository
import com.cephcoding.easydrop.core.transfer.data.TransferRepository
import com.cephcoding.easydrop.core.transfer.model.Transfer
import com.cephcoding.easydrop.core.transfer.model.TransferState
import com.cephcoding.easydrop.core.transfer.model.TransferStateMachine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

class HomeViewModel(
    userPreferencesRepository: UserPreferencesRepository,
    transferRepository: TransferRepository
) : ViewModel() {

    val uiState: StateFlow<HomeUiState> = combine<UserPreferences, List<Transfer>, HomeUiState>(
        userPreferencesRepository.userPreferences,
        transferRepository.observeAll()
    ) { preferences, transfers ->
        val completed = transfers.filter { it.state == TransferState.COMPLETED }
        HomeUiState.Content(
            deviceDisplayName = preferences.deviceDisplayName,
            recentTransfers = transfers.sortedByDescending { it.updatedAt }.take(5),
            hasActiveTransfer = transfers.any { !TransferStateMachine.isTerminal(it.state) },
            completedCount = completed.size,
            totalBytesTransferred = completed.sumOf { it.committedBytes }
        )
    }
        .catch { throwable -> emit(HomeUiState.Error(throwable.message ?: "Unable to load your device info")) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = HomeUiState.Loading
        )
}
