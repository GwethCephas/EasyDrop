package com.cephcoding.easydrop.feature.home

sealed interface HomeUiState {
    data object Loading : HomeUiState
    data class Content(val deviceDisplayName: String) : HomeUiState
    data class Error(val message: String) : HomeUiState
}
