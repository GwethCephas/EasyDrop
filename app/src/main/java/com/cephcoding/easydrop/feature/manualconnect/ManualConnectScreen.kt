package com.cephcoding.easydrop.feature.manualconnect

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cephcoding.easydrop.R
import com.cephcoding.easydrop.core.designsystem.component.ErrorState
import com.cephcoding.easydrop.core.designsystem.component.PrimaryButton
import com.cephcoding.easydrop.core.designsystem.theme.EasyDropSpacing
import com.cephcoding.easydrop.permission.rememberLocalNetworkPermissionState
import org.koin.androidx.compose.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualConnectScreen(
    onBack: () -> Unit,
    onConnect: (host: String, port: Int) -> Unit,
    viewModel: ManualConnectViewModel = koinViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val permissionState = rememberLocalNetworkPermissionState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.manual_connect_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.navigate_back))
                    }
                }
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
            Column(
                modifier = Modifier.fillMaxSize().padding(innerPadding).padding(EasyDropSpacing.medium)
            ) {
                OutlinedTextField(
                    value = uiState.host,
                    onValueChange = viewModel::onHostChanged,
                    label = { Text(stringResource(R.string.manual_connect_host_label)) },
                    isError = uiState.hostError,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(EasyDropSpacing.small))
                OutlinedTextField(
                    value = uiState.port,
                    onValueChange = viewModel::onPortChanged,
                    label = { Text(stringResource(R.string.manual_connect_port_label)) },
                    isError = uiState.portError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(EasyDropSpacing.medium))
                PrimaryButton(
                    text = stringResource(R.string.manual_connect_submit),
                    onClick = { onConnect(uiState.host.trim(), uiState.port.trim().toInt()) },
                    enabled = uiState.canConnect
                )
            }
        }
    }
}
