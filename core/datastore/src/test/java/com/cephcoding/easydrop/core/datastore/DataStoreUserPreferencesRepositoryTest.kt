package com.cephcoding.easydrop.core.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.cash.turbine.test
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.io.File

class DataStoreUserPreferencesRepositoryTest {

    private lateinit var testFile: File
    private lateinit var repository: UserPreferencesRepository

    @Before
    fun setUp() {
        testFile = File.createTempFile("user_preferences_test", ".preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(produceFile = { testFile })
        repository = DataStoreUserPreferencesRepository(
            dataStore = dataStore,
            defaultDeviceDisplayName = "Default Device"
        )
    }

    @After
    fun tearDown() {
        testFile.delete()
    }

    @Test
    fun `emits default device name when nothing has been saved`() = runBlocking {
        repository.userPreferences.test {
            assertEquals("Default Device", awaitItem().deviceDisplayName)
        }
    }

    @Test
    fun `emits updated device name after setDeviceDisplayName`() = runBlocking {
        repository.userPreferences.test {
            assertEquals("Default Device", awaitItem().deviceDisplayName)

            repository.setDeviceDisplayName("My Pixel")

            assertEquals("My Pixel", awaitItem().deviceDisplayName)
        }
    }
}
