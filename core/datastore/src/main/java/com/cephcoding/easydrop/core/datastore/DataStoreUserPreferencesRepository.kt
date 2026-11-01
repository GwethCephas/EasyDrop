package com.cephcoding.easydrop.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val DEVICE_DISPLAY_NAME_KEY = stringPreferencesKey("device_display_name")

class DataStoreUserPreferencesRepository(
    private val dataStore: DataStore<Preferences>,
    private val defaultDeviceDisplayName: String
) : UserPreferencesRepository {

    override val userPreferences: Flow<UserPreferences> =
        dataStore.data.map { preferences ->
            UserPreferences(
                deviceDisplayName = preferences[DEVICE_DISPLAY_NAME_KEY] ?: defaultDeviceDisplayName
            )
        }

    override suspend fun setDeviceDisplayName(name: String) {
        dataStore.edit { preferences ->
            preferences[DEVICE_DISPLAY_NAME_KEY] = name
        }
    }
}
