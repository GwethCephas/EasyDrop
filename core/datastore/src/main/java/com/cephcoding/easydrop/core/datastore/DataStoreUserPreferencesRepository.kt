package com.cephcoding.easydrop.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

private val DEVICE_ID_KEY = stringPreferencesKey("device_id")
private val DEVICE_DISPLAY_NAME_KEY = stringPreferencesKey("device_display_name")

class DataStoreUserPreferencesRepository(
    private val dataStore: DataStore<Preferences>,
    private val defaultDeviceDisplayName: String
) : UserPreferencesRepository {

    override val userPreferences: Flow<UserPreferences> =
        dataStore.data
            .onStart { ensureDeviceId() }
            .map { preferences ->
                UserPreferences(
                    deviceId = preferences[DEVICE_ID_KEY]!!,
                    deviceDisplayName = preferences[DEVICE_DISPLAY_NAME_KEY] ?: defaultDeviceDisplayName
                )
            }

    override suspend fun setDeviceDisplayName(name: String) {
        dataStore.edit { preferences ->
            preferences[DEVICE_DISPLAY_NAME_KEY] = name
        }
    }

    private suspend fun ensureDeviceId() {
        dataStore.edit { preferences ->
            if (preferences[DEVICE_ID_KEY] == null) {
                preferences[DEVICE_ID_KEY] = UUID.randomUUID().toString()
            }
        }
    }
}
