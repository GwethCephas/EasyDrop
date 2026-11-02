package com.cephcoding.easydrop.feature.nearbydevices

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cephcoding.easydrop.R
import com.cephcoding.easydrop.core.designsystem.component.ActionCard
import com.cephcoding.easydrop.core.designsystem.component.EmptyState
import com.cephcoding.easydrop.core.designsystem.component.ErrorState
import com.cephcoding.easydrop.core.designsystem.component.LoadingState
import com.cephcoding.easydrop.core.designsystem.component.PrimaryButton
import com.cephcoding.easydrop.core.designsystem.theme.EasyDropSpacing
import com.cephcoding.easydrop.core.network.model.DiscoveredDevice
import com.cephcoding.easydrop.permission.rememberLocalNetworkPermissionState
import org.koin.androidx.compose.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NearbyDevicesScreen(
    onBack: () -> Unit,
    onDeviceSelected: (DiscoveredDevice) -> Unit,
    onManualConnect: () -> Unit,
    viewModel: NearbyDevicesViewModel = koinViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val permissionState = rememberLocalNetworkPermissionState()

    LaunchedEffect(permissionState.isGranted) {
        if (permissionState.isGranted) {
            viewModel.startDiscovery()
        } else {
            permissionState.request()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.home_devices_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.navigate_back))
                    }
                }
            )
        },
        bottomBar = {
            PrimaryButton(
                text = stringResource(R.string.nearby_devices_manual_connect),
                onClick = onManualConnect,
                modifier = Modifier.fillMaxWidth().padding(EasyDropSpacing.medium)
            )
        }
    ) { innerPadding ->
        if (!permissionState.isGranted) {
            ErrorState(
                message = stringResource(R.string.local_network_permission_required),
                onRetry = permissionState.request,
                modifier = Modifier.fillMaxSize().padding(innerPadding)
            )
        } else {
            when (val state = uiState) {
                is NearbyDevicesUiState.Loading -> LoadingState(modifier = Modifier.fillMaxSize().padding(innerPadding))
                is NearbyDevicesUiState.Empty -> EmptyState(
                    title = stringResource(R.string.nearby_devices_empty_title),
                    message = stringResource(R.string.nearby_devices_empty_message),
                    icon = Icons.Filled.Devices,
                    modifier = Modifier.fillMaxSize().padding(innerPadding)
                )
                is NearbyDevicesUiState.Error -> ErrorState(
                    message = state.message,
                    onRetry = viewModel::retry,
                    modifier = Modifier.fillMaxSize().padding(innerPadding)
                )
                is NearbyDevicesUiState.Content -> NearbyDevicesList(
                    devices = state.devices,
                    onDeviceSelected = onDeviceSelected,
                    contentPadding = innerPadding
                )
            }
        }
    }
}

@Composable
private fun NearbyDevicesList(
    devices: List<DiscoveredDevice>,
    onDeviceSelected: (DiscoveredDevice) -> Unit,
    contentPadding: PaddingValues
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding
    ) {
        items(devices, key = { it.serviceName }) { device ->
            ActionCard(
                title = device.deviceName,
                subtitle = "${device.host}:${device.port}",
                icon = Icons.Filled.Devices,
                onClick = { onDeviceSelected(device) },
                modifier = Modifier.padding(horizontal = EasyDropSpacing.medium, vertical = EasyDropSpacing.extraSmall)
            )
        }
    }
}
