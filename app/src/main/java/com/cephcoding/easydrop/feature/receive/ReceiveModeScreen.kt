package com.cephcoding.easydrop.feature.receive

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cephcoding.easydrop.R
import com.cephcoding.easydrop.core.designsystem.component.ConfirmationDialog
import com.cephcoding.easydrop.core.designsystem.component.ErrorState
import com.cephcoding.easydrop.core.designsystem.component.LoadingState
import com.cephcoding.easydrop.core.designsystem.component.PhaseCrossfade
import com.cephcoding.easydrop.core.designsystem.component.PrimaryButton
import com.cephcoding.easydrop.core.designsystem.theme.EasyDropSpacing
import com.cephcoding.easydrop.feature.transfer.formatFileSize
import com.cephcoding.easydrop.permission.rememberLocalNetworkPermissionState
import org.koin.androidx.compose.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReceiveModeScreen(
    onBack: () -> Unit,
    onViewTransfers: () -> Unit,
    viewModel: ReceiveModeViewModel = koinViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val incomingRequest by viewModel.incomingRequest.collectAsStateWithLifecycle()
    val permissionState = rememberLocalNetworkPermissionState()

    incomingRequest?.let { request ->
        ConfirmationDialog(
            title = stringResource(R.string.incoming_transfer_title),
            message = stringResource(
                R.string.incoming_transfer_message,
                request.peerDeviceName,
                request.metadata.fileName,
                formatFileSize(request.metadata.sizeBytes)
            ),
            confirmLabel = stringResource(R.string.incoming_transfer_accept),
            dismissLabel = stringResource(R.string.incoming_transfer_reject),
            onConfirm = { viewModel.acceptIncoming(request.transferId) },
            onDismiss = { viewModel.rejectIncoming(request.transferId) }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.home_receive_title)) },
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
            ReceiveModeContent(
                uiState = uiState,
                onStart = viewModel::startReceiving,
                onStop = viewModel::stopReceiving,
                onViewTransfers = onViewTransfers,
                contentPadding = innerPadding
            )
        }
    }
}

@Composable
private fun ReceiveModeContent(
    uiState: ReceiveModeUiState,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onViewTransfers: () -> Unit,
    contentPadding: PaddingValues
) {
    PhaseCrossfade(state = uiState, phaseOf = { it::class }, label = "receiveModeState") { state ->
    when (state) {
        is ReceiveModeUiState.Starting -> LoadingState(
            modifier = Modifier.fillMaxSize().padding(contentPadding),
            message = stringResource(R.string.receive_mode_starting)
        )

        is ReceiveModeUiState.Failed -> ErrorState(
            message = state.message,
            onRetry = onStart,
            modifier = Modifier.fillMaxSize().padding(contentPadding)
        )

        is ReceiveModeUiState.Idle -> Column(
            modifier = Modifier.fillMaxSize().padding(contentPadding).padding(EasyDropSpacing.medium),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(stringResource(R.string.receive_mode_idle_message), style = MaterialTheme.typography.bodyLarge)
            Spacer(modifier = Modifier.height(EasyDropSpacing.medium))
            PrimaryButton(text = stringResource(R.string.receive_mode_start), onClick = onStart)
        }

        is ReceiveModeUiState.Discoverable -> Column(
            modifier = Modifier.fillMaxSize().padding(contentPadding).padding(EasyDropSpacing.medium),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.receive_mode_discoverable_as, state.deviceDisplayName),
                style = MaterialTheme.typography.bodyLarge
            )
            Spacer(modifier = Modifier.height(EasyDropSpacing.medium))
            if (state.pin != null) {
                Text(text = state.pin, style = MaterialTheme.typography.displaySmall)
                Spacer(modifier = Modifier.height(EasyDropSpacing.small))
                Text(
                    text = stringResource(R.string.receive_mode_pin_prompt),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    text = stringResource(R.string.receive_mode_waiting),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(EasyDropSpacing.medium))
            PrimaryButton(text = stringResource(R.string.receive_mode_stop), onClick = onStop)
        }

        is ReceiveModeUiState.Paired -> Column(
            modifier = Modifier.fillMaxSize().padding(contentPadding).padding(EasyDropSpacing.medium),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.receive_mode_paired_with, state.peerDeviceName),
                style = MaterialTheme.typography.headlineSmall
            )
            Spacer(modifier = Modifier.height(EasyDropSpacing.medium))
            PrimaryButton(text = stringResource(R.string.receive_mode_view_transfers), onClick = onViewTransfers)
            Spacer(modifier = Modifier.height(EasyDropSpacing.small))
            PrimaryButton(text = stringResource(R.string.receive_mode_stop), onClick = onStop)
        }
    }
    }
}
