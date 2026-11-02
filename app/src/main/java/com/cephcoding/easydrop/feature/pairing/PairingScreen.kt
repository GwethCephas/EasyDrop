package com.cephcoding.easydrop.feature.pairing

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cephcoding.easydrop.R
import com.cephcoding.easydrop.core.designsystem.component.ErrorState
import com.cephcoding.easydrop.core.designsystem.component.LoadingState
import com.cephcoding.easydrop.core.designsystem.component.PrimaryButton
import com.cephcoding.easydrop.core.designsystem.theme.EasyDropSpacing
import org.koin.androidx.compose.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PairingScreen(
    host: String,
    port: Int,
    knownDeviceName: String?,
    onBack: () -> Unit,
    onPaired: (sessionId: String, peerDeviceName: String) -> Unit,
    viewModel: PairingViewModel = koinViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(host, port) {
        viewModel.connect(host, port, knownDeviceName)
    }

    LaunchedEffect(uiState) {
        val connected = uiState
        if (connected is PairingUiState.Connected) {
            onPaired(connected.sessionId, connected.remoteDeviceName)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.pairing_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.navigate_back))
                    }
                }
            )
        }
    ) { innerPadding ->
        when (val state = uiState) {
            is PairingUiState.Connecting -> LoadingState(
                message = stringResource(R.string.pairing_connecting),
                modifier = Modifier.fillMaxSize().padding(innerPadding)
            )

            is PairingUiState.AwaitingPin -> PinEntry(
                remoteDeviceName = state.remoteDeviceName,
                onSubmit = viewModel::submitPin,
                contentPadding = innerPadding
            )

            is PairingUiState.Authenticating -> LoadingState(
                message = stringResource(R.string.pairing_authenticating),
                modifier = Modifier.fillMaxSize().padding(innerPadding)
            )

            is PairingUiState.Connected -> LoadingState(
                message = stringResource(R.string.pairing_connected),
                modifier = Modifier.fillMaxSize().padding(innerPadding)
            )

            is PairingUiState.Failed -> ErrorState(
                message = state.message,
                onRetry = viewModel::retry,
                modifier = Modifier.fillMaxSize().padding(innerPadding)
            )
        }
    }
}

@Composable
private fun PinEntry(
    remoteDeviceName: String,
    onSubmit: (String) -> Unit,
    contentPadding: PaddingValues
) {
    var pin by remember { mutableStateOf("") }
    Column(
        modifier = Modifier.fillMaxSize().padding(contentPadding).padding(EasyDropSpacing.medium),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.pairing_prompt, remoteDeviceName),
            style = MaterialTheme.typography.bodyLarge
        )
        Spacer(modifier = Modifier.height(EasyDropSpacing.medium))
        OutlinedTextField(
            value = pin,
            onValueChange = { input -> if (input.length <= 6 && input.all(Char::isDigit)) pin = input },
            label = { Text(stringResource(R.string.pairing_pin_label)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            singleLine = true
        )
        Spacer(modifier = Modifier.height(EasyDropSpacing.medium))
        PrimaryButton(
            text = stringResource(R.string.pairing_submit),
            onClick = { onSubmit(pin) },
            enabled = pin.length == 6
        )
    }
}
