package com.cephcoding.easydrop.feature.comingsoon

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Construction
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.cephcoding.easydrop.R
import com.cephcoding.easydrop.core.designsystem.component.EmptyState
import com.cephcoding.easydrop.navigation.HomeFeature

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComingSoonScreen(feature: HomeFeature, onBack: () -> Unit) {
    val featureTitle = stringResource(feature.titleRes)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(featureTitle) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.navigate_back)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        EmptyState(
            title = stringResource(R.string.coming_soon_title, featureTitle),
            message = stringResource(R.string.coming_soon_message),
            icon = Icons.Filled.Construction,
            modifier = Modifier.padding(innerPadding)
        )
    }
}
