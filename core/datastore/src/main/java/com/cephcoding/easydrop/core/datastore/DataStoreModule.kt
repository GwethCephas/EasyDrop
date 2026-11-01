package com.cephcoding.easydrop.core.datastore

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import org.koin.dsl.module

private const val USER_PREFERENCES_DATASTORE_NAME = "user_preferences"

val datastoreModule = module {
    single<DataStore<Preferences>> {
        val context = get<Context>()
        PreferenceDataStoreFactory.create(
            produceFile = { context.preferencesDataStoreFile(USER_PREFERENCES_DATASTORE_NAME) }
        )
    }

    single<UserPreferencesRepository> {
        DataStoreUserPreferencesRepository(
            dataStore = get(),
            defaultDeviceDisplayName = "${Build.MANUFACTURER} ${Build.MODEL}"
        )
    }
}
