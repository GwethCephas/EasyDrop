package com.cephcoding.easydrop.feature.manualconnect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ManualConnectViewModelTest {

    @Test
    fun `isValidHost accepts a well-formed IPv4 address`() {
        assertTrue(isValidHost("192.168.1.5"))
    }

    @Test
    fun `isValidHost rejects out-of-range octets and malformed input`() {
        assertFalse(isValidHost("256.1.1.1"))
        assertFalse(isValidHost("not-an-ip"))
        assertFalse(isValidHost(""))
        assertFalse(isValidHost("192.168.1"))
    }

    @Test
    fun `isValidPort accepts values in range`() {
        assertTrue(isValidPort("1"))
        assertTrue(isValidPort("65535"))
        assertTrue(isValidPort("8080"))
    }

    @Test
    fun `isValidPort rejects out-of-range or non-numeric values`() {
        assertFalse(isValidPort("0"))
        assertFalse(isValidPort("65536"))
        assertFalse(isValidPort("abc"))
        assertFalse(isValidPort(""))
    }

    @Test
    fun `canConnect is false until both host and port are valid`() {
        val viewModel = ManualConnectViewModel()

        viewModel.onHostChanged("192.168.1.5")
        assertFalse(viewModel.uiState.value.canConnect)

        viewModel.onPortChanged("12345")
        assertTrue(viewModel.uiState.value.canConnect)
    }

    @Test
    fun `invalid host sets hostError and blocks canConnect`() {
        val viewModel = ManualConnectViewModel()

        viewModel.onHostChanged("not-an-ip")
        viewModel.onPortChanged("12345")

        assertEquals(true, viewModel.uiState.value.hostError)
        assertFalse(viewModel.uiState.value.canConnect)
    }

    @Test
    fun `invalid port sets portError and blocks canConnect`() {
        val viewModel = ManualConnectViewModel()

        viewModel.onHostChanged("192.168.1.5")
        viewModel.onPortChanged("99999")

        assertEquals(true, viewModel.uiState.value.portError)
        assertFalse(viewModel.uiState.value.canConnect)
    }
}
