package com.cephcoding.easydrop.feature.transfermanager

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cephcoding.easydrop.R
import com.cephcoding.easydrop.core.designsystem.component.EmptyState
import com.cephcoding.easydrop.core.designsystem.component.ErrorState
import com.cephcoding.easydrop.core.designsystem.component.LoadingState
import com.cephcoding.easydrop.core.designsystem.component.PhaseCrossfade
import com.cephcoding.easydrop.core.designsystem.theme.EasyDropSpacing
import com.cephcoding.easydrop.core.transfer.model.Transfer
import com.cephcoding.easydrop.feature.transfer.TransferGridTile
import org.koin.androidx.compose.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransferManagerScreen(
    onBack: () -> Unit,
    onTransferSelected: (transfer: Transfer) -> Unit,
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
        PhaseCrossfade(state = uiState, phaseOf = { it::class }, label = "transferManagerState") { state ->
            when (state) {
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
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = EasyDropSpacing.medium,
                                end = EasyDropSpacing.medium,
                                top = innerPadding.calculateTopPadding() + EasyDropSpacing.small,
                                bottom = innerPadding.calculateBottomPadding() + EasyDropSpacing.small
                            ),
                            horizontalArrangement = Arrangement.spacedBy(EasyDropSpacing.small),
                            verticalArrangement = Arrangement.spacedBy(EasyDropSpacing.small)
                        ) {
                            items(state.transfers, key = { it.transferId }) { transfer ->
                                TransferGridTile(
                                    transfer = transfer,
                                    onClick = { onTransferSelected(transfer) },
                                    modifier = Modifier.animateItem()
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
