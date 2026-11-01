package com.cephcoding.easydrop.core.datastore

import kotlinx.coroutines.flow.Flow

interface UserPreferencesRepository {
    val userPreferences: Flow<UserPreferences>

    suspend fun setDeviceDisplayName(name: String)
}
