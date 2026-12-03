package com.cephcoding.easydrop.feature.nearbydevices

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cephcoding.easydrop.R
import com.cephcoding.easydrop.core.designsystem.component.ActionCard
import com.cephcoding.easydrop.core.designsystem.component.ErrorState
import com.cephcoding.easydrop.core.designsystem.component.PhaseCrossfade
import com.cephcoding.easydrop.core.designsystem.component.PrimaryButton
import com.cephcoding.easydrop.core.designsystem.component.RadarScanEffect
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
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.navigate_back)
                        )
                    }
                }
            )
        },
        bottomBar = {
            PrimaryButton(
                text = stringResource(R.string.nearby_devices_manual_connect),
                onClick = onManualConnect,
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(EasyDropSpacing.small)
            )
        }
    ) { innerPadding ->
        if (!permissionState.isGranted) {
            ErrorState(
                message = stringResource(R.string.local_network_permission_required),
                onRetry = permissionState.request,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )
        } else {
            PhaseCrossfade(
                state = uiState,
                phaseOf = { it::class },
                label = "nearbyDevicesState"
            ) { state ->
                when (state) {
                    is NearbyDevicesUiState.Loading -> ScanningState(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    )

                    is NearbyDevicesUiState.Empty -> EmptyDiscoveryState(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    )

                    is NearbyDevicesUiState.Error -> ErrorState(
                        message = state.message,
                        onRetry = viewModel::retry,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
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
}

@Composable
private fun ScanningState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        RadarScanEffect(icon = Icons.Filled.Devices, modifier = Modifier.size(160.dp))
        Text(
            text = stringResource(R.string.nearby_devices_scanning),
            modifier = Modifier.padding(top = EasyDropSpacing.large),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun EmptyDiscoveryState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(EasyDropSpacing.large),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        RadarScanEffect(icon = Icons.Filled.Devices, modifier = Modifier.size(160.dp))
        Text(
            text = stringResource(R.string.nearby_devices_empty_title),
            modifier = Modifier.padding(top = EasyDropSpacing.large),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Text(
            text = stringResource(R.string.nearby_devices_empty_message),
            modifier = Modifier.padding(top = EasyDropSpacing.small),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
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
                modifier = Modifier
                    .animateItem()
                    .padding(
                        horizontal = EasyDropSpacing.medium,
                        vertical = EasyDropSpacing.extraSmall
                    )
            )
        }
    }
}
