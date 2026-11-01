package com.cephcoding.easydrop.feature.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cephcoding.easydrop.R
import com.cephcoding.easydrop.core.designsystem.component.ActionCard
import com.cephcoding.easydrop.core.designsystem.component.ErrorState
import com.cephcoding.easydrop.core.designsystem.component.LoadingState
import com.cephcoding.easydrop.core.designsystem.theme.EasyDropSpacing
import com.cephcoding.easydrop.core.designsystem.theme.EasyDropTheme
import com.cephcoding.easydrop.navigation.HomeFeature
import org.koin.androidx.compose.koinViewModel

private fun HomeFeature.icon(): ImageVector = when (this) {
    HomeFeature.SEND -> Icons.AutoMirrored.Filled.Send
    HomeFeature.RECEIVE -> Icons.Filled.Download
    HomeFeature.NEARBY_DEVICES -> Icons.Filled.Devices
    HomeFeature.TRANSFER_ACTIVITY -> Icons.Filled.History
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onNavigateToFeature: (HomeFeature) -> Unit,
    viewModel: HomeViewModel = koinViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.app_name)) }) }
    ) { innerPadding ->
        when (val state = uiState) {
            is HomeUiState.Loading -> LoadingState(modifier = Modifier.padding(innerPadding))
            is HomeUiState.Error -> ErrorState(
                message = state.message,
                modifier = Modifier.padding(innerPadding)
            )
            is HomeUiState.Content -> HomeContent(
                deviceDisplayName = state.deviceDisplayName,
                onNavigateToFeature = onNavigateToFeature,
                contentPadding = innerPadding
            )
        }
    }
}

@Composable
private fun HomeContent(
    deviceDisplayName: String,
    onNavigateToFeature: (HomeFeature) -> Unit,
    contentPadding: PaddingValues
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding
    ) {
        item {
            Column(modifier = Modifier.padding(EasyDropSpacing.medium)) {
                Text(
                    text = stringResource(R.string.home_this_device_label),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = deviceDisplayName,
                    style = MaterialTheme.typography.titleLarge
                )
            }
        }
        items(HomeFeature.entries.toList()) { feature ->
            ActionCard(
                title = stringResource(feature.titleRes),
                subtitle = stringResource(feature.subtitleRes),
                icon = feature.icon(),
                onClick = { onNavigateToFeature(feature) },
                modifier = Modifier.padding(horizontal = EasyDropSpacing.medium, vertical = EasyDropSpacing.extraSmall)
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun HomeContentPreview() {
    EasyDropTheme {
        HomeContent(
            deviceDisplayName = "Pixel 9",
            onNavigateToFeature = {},
            contentPadding = PaddingValues(0.dp)
        )
    }
}
