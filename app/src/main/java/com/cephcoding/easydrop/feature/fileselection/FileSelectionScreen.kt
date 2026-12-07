package com.cephcoding.easydrop.feature.fileselection

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cephcoding.easydrop.R
import com.cephcoding.easydrop.core.designsystem.component.EmptyState
import com.cephcoding.easydrop.core.designsystem.component.FileRow
import com.cephcoding.easydrop.core.designsystem.component.MediaThumbnail
import com.cephcoding.easydrop.core.designsystem.component.PrimaryButton
import com.cephcoding.easydrop.core.designsystem.component.fileIconFor
import com.cephcoding.easydrop.core.designsystem.theme.EasyDropSpacing
import com.cephcoding.easydrop.feature.transfer.formatFileSize
import org.koin.androidx.compose.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileSelectionScreen(
    sessionId: String,
    peerDeviceName: String,
    onBack: () -> Unit,
    onSent: () -> Unit,
    viewModel: FileSelectionViewModel = koinViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val pickFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> viewModel.addFiles(uris.map { it.toString() }) }

    LaunchedEffect(uiState.sendCompleted) {
        if (uiState.sendCompleted) onSent()
    }

    LaunchedEffect(uiState.errorMessage) {
        uiState.errorMessage?.let { snackbarHostState.showSnackbar(it) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.file_selection_title, peerDeviceName)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.navigate_back))
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) { data -> Snackbar(snackbarData = data) } }
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            if (uiState.files.isEmpty()) {
                EmptyState(
                    title = stringResource(R.string.file_selection_empty_message),
                    modifier = Modifier.weight(1f)
                )
            } else {
                Text(
                    text = pluralStringResource(
                        R.plurals.file_selection_summary,
                        uiState.files.size,
                        uiState.files.size,
                        formatFileSize(uiState.files.sumOf { it.sizeBytes })
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = EasyDropSpacing.medium, vertical = EasyDropSpacing.small)
                )
                LazyColumn(modifier = Modifier.weight(1f).padding(horizontal = EasyDropSpacing.medium)) {
                    items(uiState.files, key = { it.uri }) { file ->
                        val isImage = file.mimeType.startsWith("image/")
                        val isVideo = file.mimeType.startsWith("video/")
                        FileRow(
                            fileName = file.displayName,
                            fileSizeLabel = formatFileSize(file.sizeBytes),
                            icon = fileIconFor(file.mimeType),
                            leadingContent = if (isImage || isVideo) {
                                {
                                    MediaThumbnail(
                                        model = Uri.parse(file.uri),
                                        contentDescription = file.displayName,
                                        fallbackIcon = fileIconFor(file.mimeType),
                                        isVideo = isVideo,
                                        modifier = Modifier.size(40.dp)
                                    )
                                }
                            } else {
                                null
                            },
                            onRemove = { viewModel.removeFile(file.uri) }
                        )
                    }
                }
            }
            Column(modifier = Modifier.padding(EasyDropSpacing.medium)) {
                PrimaryButton(
                    text = stringResource(R.string.file_selection_pick_files),
                    onClick = { pickFilesLauncher.launch(arrayOf("*/*")) }
                )
                Spacer(modifier = Modifier.height(EasyDropSpacing.small))
                PrimaryButton(
                    text = stringResource(R.string.file_selection_send),
                    onClick = { viewModel.send(sessionId) },
                    enabled = uiState.canSend
                )
            }
        }
    }
}
