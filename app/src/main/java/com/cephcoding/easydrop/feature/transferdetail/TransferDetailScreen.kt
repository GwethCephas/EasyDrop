package com.cephcoding.easydrop.feature.transferdetail

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cephcoding.easydrop.R
import com.cephcoding.easydrop.core.designsystem.component.ErrorState
import com.cephcoding.easydrop.core.designsystem.component.LoadingState
import com.cephcoding.easydrop.core.designsystem.component.MediaThumbnail
import com.cephcoding.easydrop.core.designsystem.component.PhaseCrossfade
import com.cephcoding.easydrop.core.designsystem.component.PrimaryButton
import com.cephcoding.easydrop.core.designsystem.component.StatusChip
import com.cephcoding.easydrop.core.designsystem.component.TransferProgressBar
import com.cephcoding.easydrop.core.designsystem.component.fileIconFor
import com.cephcoding.easydrop.core.designsystem.theme.EasyDropSpacing
import com.cephcoding.easydrop.core.transfer.model.Transfer
import com.cephcoding.easydrop.core.transfer.model.TransferDirection
import com.cephcoding.easydrop.core.transfer.model.TransferState
import com.cephcoding.easydrop.core.transfer.model.resolveMediaSource
import com.cephcoding.easydrop.feature.transfer.CANCELLABLE_TRANSFER_STATES
import com.cephcoding.easydrop.feature.transfer.PAUSABLE_TRANSFER_STATES
import com.cephcoding.easydrop.feature.transfer.RESUMABLE_TRANSFER_STATES
import com.cephcoding.easydrop.feature.transfer.transferResumeOrRetryLabel
import com.cephcoding.easydrop.feature.transfer.transferStateLabel
import com.cephcoding.easydrop.feature.transfer.transferStateTone
import com.cephcoding.easydrop.media.toCoilModel
import org.koin.androidx.compose.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransferDetailScreen(
    transferId: String,
    onBack: () -> Unit,
    onOpenImageViewer: (transferId: String) -> Unit,
    onOpenVideoPlayer: (transferId: String) -> Unit,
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
        PhaseCrossfade(state = uiState, phaseOf = { it::class }, label = "transferDetailState") { state ->
            when (state) {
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
                    onPause = { viewModel.pause(transferId) },
                    onResume = { viewModel.resume(transferId) },
                    onCancel = { viewModel.cancel(transferId) },
                    onOpenImageViewer = { onOpenImageViewer(transferId) },
                    onOpenVideoPlayer = { onOpenVideoPlayer(transferId) },
                    modifier = Modifier.fillMaxSize().padding(innerPadding)
                )
            }
        }
    }
}

@Composable
private fun TransferDetailContent(
    transfer: Transfer,
    onSave: (destinationUri: String) -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onOpenImageViewer: () -> Unit,
    onOpenVideoPlayer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(transfer.metadata.mimeType)
    ) { uri -> uri?.let { onSave(it.toString()) } }

    Column(modifier = modifier.padding(EasyDropSpacing.medium)) {
        val mimeType = transfer.metadata.mimeType
        val isImage = mimeType.startsWith("image/")
        val isVideo = mimeType.startsWith("video/")
        val isPreviewable = transfer.direction == TransferDirection.SEND || transfer.state == TransferState.COMPLETED
        val canOpenViewer = (isImage || isVideo) && isPreviewable

        MediaThumbnail(
            model = if (canOpenViewer) transfer.resolveMediaSource().toCoilModel() else null,
            contentDescription = transfer.metadata.fileName,
            fallbackIcon = fileIconFor(mimeType),
            isVideo = isVideo,
            modifier = Modifier
                .fillMaxWidth()
                .height(280.dp)
                .then(
                    if (canOpenViewer) {
                        Modifier.clickable { if (isImage) onOpenImageViewer() else onOpenVideoPlayer() }
                    } else {
                        Modifier
                    }
                )
        )

        Spacer(modifier = Modifier.height(EasyDropSpacing.medium))
        StatusChip(label = transferStateLabel(transfer.state), tone = transferStateTone(transfer.state))

        if (transfer.state == TransferState.TRANSFERRING || transfer.state == TransferState.VERIFYING) {
            Spacer(modifier = Modifier.height(EasyDropSpacing.medium))
            TransferProgressBar(
                progressFraction = if (transfer.metadata.sizeBytes > 0) {
                    transfer.committedBytes.toFloat() / transfer.metadata.sizeBytes.toFloat()
                } else {
                    0f
                },
                indeterminate = transfer.state == TransferState.VERIFYING
            )
        }

        val failureReason = transfer.failureReason
        if (failureReason != null) {
            Spacer(modifier = Modifier.height(EasyDropSpacing.small))
            DetailRow(stringResource(R.string.transfer_detail_failure_reason), failureReason)
        }

        if (transfer.state == TransferState.COMPLETED &&
            transfer.direction == TransferDirection.RECEIVE &&
            transfer.destinationUri == null
        ) {
            Spacer(modifier = Modifier.height(EasyDropSpacing.medium))
            PrimaryButton(
                text = stringResource(R.string.transfer_detail_save),
                onClick = { createDocumentLauncher.launch(transfer.metadata.fileName) }
            )
        }

        val showActions = transfer.state in PAUSABLE_TRANSFER_STATES ||
            transfer.state in RESUMABLE_TRANSFER_STATES ||
            transfer.state in CANCELLABLE_TRANSFER_STATES
        if (showActions) {
            Spacer(modifier = Modifier.height(EasyDropSpacing.medium))
            Row {
                if (transfer.state in PAUSABLE_TRANSFER_STATES) {
                    TextButton(onClick = onPause) { Text(stringResource(R.string.transfer_action_pause)) }
                }
                if (transfer.state in RESUMABLE_TRANSFER_STATES) {
                    TextButton(onClick = onResume) { Text(transferResumeOrRetryLabel(transfer.state)) }
                }
                if (transfer.state in CANCELLABLE_TRANSFER_STATES) {
                    TextButton(onClick = onCancel) { Text(stringResource(R.string.transfer_action_cancel)) }
                }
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
