package com.cephcoding.easydrop.feature.home

import app.cash.turbine.test
import com.cephcoding.easydrop.core.datastore.UserPreferences
import com.cephcoding.easydrop.core.datastore.UserPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `uiState emits Content once the preferences flow emits`() = runTest {
        val repository = FakeUserPreferencesRepository(
            flow { emit(UserPreferences(deviceId = "test-device-id", deviceDisplayName = "Test Device")) }
        )
        val viewModel = HomeViewModel(repository)

        viewModel.uiState.test {
            assertEquals(HomeUiState.Loading, awaitItem())
            assertEquals(HomeUiState.Content("Test Device"), awaitItem())
        }
    }

    @Test
    fun `uiState emits Error when the preferences flow fails`() = runTest {
        val repository = FakeUserPreferencesRepository(
            flow { throw IllegalStateException("boom") }
        )
        val viewModel = HomeViewModel(repository)

        viewModel.uiState.test {
            assertEquals(HomeUiState.Loading, awaitItem())
            val errorState = awaitItem()
            assertTrue(errorState is HomeUiState.Error)
        }
    }

    private class FakeUserPreferencesRepository(
        override val userPreferences: Flow<UserPreferences>
    ) : UserPreferencesRepository {
        override suspend fun setDeviceDisplayName(name: String) {
            error("Not used in this test")
        }
    }
}
