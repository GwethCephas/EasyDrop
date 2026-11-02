package com.cephcoding.easydrop.feature.transfermanager

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cephcoding.easydrop.R
import com.cephcoding.easydrop.core.designsystem.component.EmptyState
import com.cephcoding.easydrop.core.designsystem.component.ErrorState
import com.cephcoding.easydrop.core.designsystem.component.FileRow
import com.cephcoding.easydrop.core.designsystem.component.LoadingState
import com.cephcoding.easydrop.core.designsystem.component.StatusChip
import com.cephcoding.easydrop.core.designsystem.component.TransferProgressBar
import com.cephcoding.easydrop.core.designsystem.theme.EasyDropSpacing
import com.cephcoding.easydrop.core.transfer.model.Transfer
import com.cephcoding.easydrop.core.transfer.model.TransferState
import com.cephcoding.easydrop.feature.transfer.formatFileSize
import com.cephcoding.easydrop.feature.transfer.transferStateLabel
import com.cephcoding.easydrop.feature.transfer.transferStateTone
import org.koin.androidx.compose.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransferManagerScreen(
    onBack: () -> Unit,
    onTransferSelected: (transferId: String) -> Unit,
    viewModel: TransferManagerViewModel = koinViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.transfer_manager_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.navigate_back))
                    }
                }
            )
        }
    ) { innerPadding ->
        when (val state = uiState) {
            is TransferManagerUiState.Loading -> LoadingState(modifier = Modifier.fillMaxSize().padding(innerPadding))

            is TransferManagerUiState.Error -> ErrorState(
                message = state.message,
                modifier = Modifier.fillMaxSize().padding(innerPadding)
            )

            is TransferManagerUiState.Content -> {
                if (state.transfers.isEmpty()) {
                    EmptyState(
                        title = stringResource(R.string.transfer_manager_empty_title),
                        message = stringResource(R.string.transfer_manager_empty_message),
                        modifier = Modifier.fillMaxSize().padding(innerPadding)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().padding(innerPadding).padding(EasyDropSpacing.medium)
                    ) {
                        items(state.transfers, key = { it.transferId }) { transfer ->
                            TransferRow(
                                transfer = transfer,
                                onClick = { onTransferSelected(transfer.transferId) },
                                onPause = { viewModel.pause(transfer.transferId) },
                                onResume = { viewModel.resume(transfer.transferId) },
                                onCancel = { viewModel.cancel(transfer.transferId) }
                            )
                        }
                    }
                }
            }
        }
    }
}

private val RESUMABLE_STATES = setOf(TransferState.PAUSED, TransferState.INTERRUPTED)
private val PAUSABLE_STATES = setOf(TransferState.TRANSFERRING)
private val CANCELLABLE_STATES = setOf(
    TransferState.QUEUED, TransferState.CONNECTING, TransferState.AWAITING_ACCEPTANCE,
    TransferState.TRANSFERRING, TransferState.PAUSED, TransferState.INTERRUPTED, TransferState.RETRYING
)

@Composable
private fun TransferRow(
    transfer: Transfer,
    onClick: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(vertical = EasyDropSpacing.extraSmall)
    ) {
        Column(modifier = Modifier.padding(EasyDropSpacing.medium)) {
            FileRow(
                fileName = transfer.metadata.fileName,
                fileSizeLabel = formatFileSize(transfer.metadata.sizeBytes),
                trailingContent = { StatusChip(label = transferStateLabel(transfer.state), tone = transferStateTone(transfer.state)) }
            )
            Text(
                text = transfer.peerDeviceName,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (transfer.state == TransferState.TRANSFERRING || transfer.state == TransferState.VERIFYING) {
                TransferProgressBar(
                    progressFraction = if (transfer.metadata.sizeBytes > 0) {
                        transfer.committedBytes.toFloat() / transfer.metadata.sizeBytes.toFloat()
                    } else {
                        0f
                    },
                    modifier = Modifier.padding(top = EasyDropSpacing.small)
                )
            }
            Row(modifier = Modifier.padding(top = EasyDropSpacing.small)) {
                if (transfer.state in PAUSABLE_STATES) {
                    TextButton(onClick = onPause) { Text(stringResource(R.string.transfer_action_pause)) }
                }
                if (transfer.state in RESUMABLE_STATES) {
                    val label = if (transfer.state == TransferState.PAUSED) {
                        R.string.transfer_action_resume
                    } else {
                        R.string.transfer_action_retry
                    }
                    TextButton(onClick = onResume) { Text(stringResource(label)) }
                }
                if (transfer.state in CANCELLABLE_STATES) {
                    TextButton(onClick = onCancel) { Text(stringResource(R.string.transfer_action_cancel)) }
                }
            }
        }
    }
}
