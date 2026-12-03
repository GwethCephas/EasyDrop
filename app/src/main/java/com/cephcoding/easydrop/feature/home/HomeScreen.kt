package com.cephcoding.easydrop.feature.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cephcoding.easydrop.R
import com.cephcoding.easydrop.core.designsystem.component.ErrorState
import com.cephcoding.easydrop.core.designsystem.component.FeatureCard
import com.cephcoding.easydrop.core.designsystem.component.FileRow
import com.cephcoding.easydrop.core.designsystem.component.LoadingState
import com.cephcoding.easydrop.core.designsystem.component.PhaseCrossfade
import com.cephcoding.easydrop.core.designsystem.component.StatusChip
import com.cephcoding.easydrop.core.designsystem.component.StatusTone
import com.cephcoding.easydrop.core.designsystem.component.TransferProgressBar
import com.cephcoding.easydrop.core.designsystem.component.fileIconFor
import com.cephcoding.easydrop.core.designsystem.theme.EasyDropMotion
import com.cephcoding.easydrop.core.designsystem.theme.EasyDropSpacing
import com.cephcoding.easydrop.core.designsystem.theme.EasyDropTheme
import com.cephcoding.easydrop.core.designsystem.theme.extendedColors
import com.cephcoding.easydrop.core.designsystem.theme.rememberReducedMotion
import com.cephcoding.easydrop.core.transfer.model.Transfer
import com.cephcoding.easydrop.core.transfer.model.TransferDirection
import com.cephcoding.easydrop.core.transfer.model.TransferMetadata
import com.cephcoding.easydrop.core.transfer.model.TransferState
import com.cephcoding.easydrop.feature.transfer.formatFileSize
import com.cephcoding.easydrop.feature.transfer.transferStateLabel
import com.cephcoding.easydrop.feature.transfer.transferStateTone
import com.cephcoding.easydrop.navigation.HomeFeature
import org.koin.androidx.compose.koinViewModel

private const val STAGGER_STEP_MILLIS = 80

private fun HomeFeature.icon(): ImageVector = when (this) {
    HomeFeature.SEND -> Icons.AutoMirrored.Filled.Send
    HomeFeature.RECEIVE -> Icons.Filled.Download
    HomeFeature.NEARBY_DEVICES -> Icons.Filled.Devices
    HomeFeature.TRANSFER_ACTIVITY -> Icons.Filled.History
}

@Composable
private fun HomeFeature.accentColor(): Color = when (this) {
    HomeFeature.SEND -> MaterialTheme.colorScheme.primary
    HomeFeature.RECEIVE -> MaterialTheme.colorScheme.secondary
    HomeFeature.NEARBY_DEVICES -> MaterialTheme.colorScheme.tertiary
    HomeFeature.TRANSFER_ACTIVITY -> MaterialTheme.extendedColors.success
}

@Composable
fun HomeScreen(
    onNavigateToFeature: (HomeFeature) -> Unit,
    viewModel: HomeViewModel = koinViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold { innerPadding ->
        PhaseCrossfade(state = uiState, phaseOf = { it::class }, label = "homeState") { state ->
            when (state) {
                is HomeUiState.Loading -> LoadingState(modifier = Modifier.padding(innerPadding))
                is HomeUiState.Error -> ErrorState(
                    message = state.message,
                    modifier = Modifier.padding(innerPadding)
                )

                is HomeUiState.Content -> HomeContent(
                    state = state,
                    onNavigateToFeature = onNavigateToFeature,
                    contentPadding = innerPadding
                )
            }
        }
    }
}

@Composable
private fun HomeContent(
    state: HomeUiState.Content,
    onNavigateToFeature: (HomeFeature) -> Unit,
    contentPadding: PaddingValues
) {
    val reducedMotion = rememberReducedMotion()
    var visible by remember { mutableStateOf(reducedMotion) }
    LaunchedEffect(Unit) {
        if (!reducedMotion) visible = true
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding
    ) {
        item {
            AnimatedSection(visible = visible, delayIndex = 0) {
                HomeHeader(
                    hasActiveTransfer = state.hasActiveTransfer
                )
            }
        }
        item {
            AnimatedSection(visible = visible, delayIndex = 1) {
                FeatureGrid(onNavigateToFeature = onNavigateToFeature)
            }
        }
        item {
            AnimatedSection(visible = visible, delayIndex = 2) {
                RecentActivitySection(state = state)
            }
        }
    }
}

@Composable
private fun AnimatedSection(
    visible: Boolean,
    delayIndex: Int,
    content: @Composable () -> Unit
) {
    val delayMillis = delayIndex * STAGGER_STEP_MILLIS
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(EasyDropMotion.STANDARD_MILLIS, delayMillis = delayMillis)) +
                slideInVertically(
                    tween(
                        EasyDropMotion.STANDARD_MILLIS,
                        delayMillis = delayMillis
                    )
                ) { it / 4 }
    ) {
        content()
    }
}

@Composable
private fun HomeHeader(hasActiveTransfer: Boolean) {
    Column(modifier = Modifier.padding(EasyDropSpacing.medium)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.WaterDrop,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Column(modifier = Modifier.padding(start = EasyDropSpacing.small)) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = stringResource(R.string.home_tagline),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            StatusChip(
                label = stringResource(if (hasActiveTransfer) R.string.home_status_active else R.string.home_status_ready),
                tone = if (hasActiveTransfer) StatusTone.INFO else StatusTone.SUCCESS,
                modifier = Modifier.padding(start = EasyDropSpacing.small)
            )
        }


    }
}

@Composable
private fun FeatureGrid(onNavigateToFeature: (HomeFeature) -> Unit) {
    Column(modifier = Modifier.padding(horizontal = EasyDropSpacing.medium)) {
        HomeFeature.entries.chunked(2).forEach { rowFeatures ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .padding(vertical = EasyDropSpacing.extraSmall),
                horizontalArrangement = Arrangement.spacedBy(EasyDropSpacing.small)
            ) {
                rowFeatures.forEach { feature ->
                    FeatureCard(
                        title = stringResource(feature.titleRes),
                        subtitle = stringResource(feature.subtitleRes),
                        icon = feature.icon(),
                        accentColor = feature.accentColor(),
                        onClick = { onNavigateToFeature(feature) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun RecentActivitySection(state: HomeUiState.Content) {
    Column(modifier = Modifier.padding(EasyDropSpacing.medium)) {
        Text(
            text = stringResource(R.string.home_recent_activity_title),
            style = MaterialTheme.typography.titleMedium
        )
        if (state.completedCount > 0) {
            Text(
                text = stringResource(R.string.home_stats_completed, state.completedCount) +
                        " · " +
                        stringResource(
                            R.string.home_stats_total_transferred,
                            formatFileSize(state.totalBytesTransferred)
                        ),
                modifier = Modifier.padding(top = EasyDropSpacing.extraSmall),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (state.recentTransfers.isEmpty()) {
            Column(modifier = Modifier.padding(top = EasyDropSpacing.medium)) {
                Icon(
                    imageVector = Icons.Filled.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.home_recent_activity_empty_title),
                    modifier = Modifier.padding(top = EasyDropSpacing.small),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = stringResource(R.string.home_recent_activity_empty_message),
                    modifier = Modifier.padding(top = EasyDropSpacing.extraSmall),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            Column(modifier = Modifier.padding(top = EasyDropSpacing.small)) {
                state.recentTransfers.forEach { transfer ->
                    RecentTransferRow(transfer = transfer)
                }
            }
        }
    }
}

@Composable
private fun RecentTransferRow(transfer: Transfer) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = EasyDropSpacing.extraSmall)
    ) {
        Column(modifier = Modifier.padding(EasyDropSpacing.medium)) {
            FileRow(
                fileName = transfer.metadata.fileName,
                fileSizeLabel = formatFileSize(transfer.metadata.sizeBytes),
                icon = fileIconFor(transfer.metadata.mimeType),
                trailingContent = {
                    StatusChip(
                        label = transferStateLabel(transfer.state),
                        tone = transferStateTone(transfer.state)
                    )
                }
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
                    indeterminate = transfer.state == TransferState.VERIFYING,
                    modifier = Modifier.padding(top = EasyDropSpacing.small)
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun HomeContentPreview() {
    EasyDropTheme {
        HomeContent(
            state = HomeUiState.Content(
                deviceDisplayName = "Pixel 9",
                recentTransfers = listOf(
                    previewTransfer(
                        id = "1",
                        fileName = "vacation-photo.jpg",
                        state = TransferState.COMPLETED,
                        sizeBytes = 2_400_000L
                    ),
                    previewTransfer(
                        id = "2",
                        fileName = "project-report.pdf",
                        state = TransferState.TRANSFERRING,
                        sizeBytes = 5_000_000L,
                        committedBytes = 2_000_000L
                    )
                ),
                hasActiveTransfer = true,
                completedCount = 1,
                totalBytesTransferred = 2_400_000L
            ),
            onNavigateToFeature = {},
            contentPadding = PaddingValues(0.dp)
        )
    }
}

private fun previewTransfer(
    id: String,
    fileName: String,
    state: TransferState,
    sizeBytes: Long,
    committedBytes: Long = sizeBytes
) = Transfer(
    transferId = id,
    peerDeviceId = "peer-id",
    peerDeviceName = "Pixel 8",
    direction = TransferDirection.SEND,
    metadata = TransferMetadata(
        fileName = fileName,
        sizeBytes = sizeBytes,
        mimeType = "application/octet-stream",
        chunkSizeBytes = 1_048_576,
        totalChunks = 1,
        expectedSha256 = "hash"
    ),
    state = state,
    committedBytes = committedBytes,
    sourceUri = null,
    stagingPath = null,
    destinationUri = null,
    failureReason = null,
    createdAt = 0L,
    updatedAt = 0L
)
