package com.cephcoding.easydrop.feature.transferdetail

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cephcoding.easydrop.R
import com.cephcoding.easydrop.core.designsystem.component.ErrorState
import com.cephcoding.easydrop.core.designsystem.component.LoadingState
import com.cephcoding.easydrop.core.designsystem.component.PrimaryButton
import com.cephcoding.easydrop.core.designsystem.component.StatusChip
import com.cephcoding.easydrop.core.designsystem.theme.EasyDropSpacing
import com.cephcoding.easydrop.core.transfer.model.Transfer
import com.cephcoding.easydrop.core.transfer.model.TransferDirection
import com.cephcoding.easydrop.core.transfer.model.TransferState
import com.cephcoding.easydrop.feature.transfer.formatFileSize
import com.cephcoding.easydrop.feature.transfer.transferStateLabel
import com.cephcoding.easydrop.feature.transfer.transferStateTone
import org.koin.androidx.compose.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransferDetailScreen(
    transferId: String,
    onBack: () -> Unit,
    viewModel: TransferDetailViewModel = koinViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(transferId) { viewModel.observe(transferId) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.transfer_detail_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.navigate_back))
                    }
                }
            )
        }
    ) { innerPadding ->
        when (val state = uiState) {
            is TransferDetailUiState.Loading -> LoadingState(modifier = Modifier.fillMaxSize().padding(innerPadding))
            is TransferDetailUiState.Error -> ErrorState(message = state.message, modifier = Modifier.fillMaxSize().padding(innerPadding))
            is TransferDetailUiState.Content -> TransferDetailContent(
                transfer = state.transfer,
                onSave = { destinationUri ->
                    val stagingPath = state.transfer.stagingPath
                    if (stagingPath != null) {
                        viewModel.saveToDestination(transferId, stagingPath, destinationUri)
                    }
                },
                modifier = Modifier.fillMaxSize().padding(innerPadding)
            )
        }
    }
}

@Composable
private fun TransferDetailContent(
    transfer: Transfer,
    onSave: (destinationUri: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(transfer.metadata.mimeType)
    ) { uri -> uri?.let { onSave(it.toString()) } }

    Column(modifier = modifier.padding(EasyDropSpacing.medium)) {
        DetailRow(stringResource(R.string.transfer_detail_file_name), transfer.metadata.fileName)
        DetailRow(stringResource(R.string.transfer_detail_file_size), formatFileSize(transfer.metadata.sizeBytes))
        DetailRow(stringResource(R.string.transfer_detail_peer), transfer.peerDeviceName)

        Spacer(modifier = Modifier.height(EasyDropSpacing.small))
        Row {
            Text(stringResource(R.string.transfer_detail_status), style = MaterialTheme.typography.bodyMedium)
            Spacer(modifier = Modifier.height(EasyDropSpacing.extraSmall))
            StatusChip(label = transferStateLabel(transfer.state), tone = transferStateTone(transfer.state))
        }

        val failureReason = transfer.failureReason
        if (failureReason != null) {
            Spacer(modifier = Modifier.height(EasyDropSpacing.small))
            DetailRow(stringResource(R.string.transfer_detail_failure_reason), failureReason)
        }

        if (transfer.state == TransferState.COMPLETED) {
            Spacer(modifier = Modifier.height(EasyDropSpacing.medium))
            Text(
                text = stringResource(R.string.transfer_detail_verified_message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (transfer.direction == TransferDirection.RECEIVE && transfer.destinationUri == null) {
                Spacer(modifier = Modifier.height(EasyDropSpacing.medium))
                PrimaryButton(
                    text = stringResource(R.string.transfer_detail_save),
                    onClick = { createDocumentLauncher.launch(transfer.metadata.fileName) }
                )
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = EasyDropSpacing.extraSmall)) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(text = value, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(2f))
    }
}
