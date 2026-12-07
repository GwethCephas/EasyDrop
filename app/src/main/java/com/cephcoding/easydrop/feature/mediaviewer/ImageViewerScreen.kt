package com.cephcoding.easydrop.feature.mediaviewer

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Size
import com.cephcoding.easydrop.R
import com.cephcoding.easydrop.core.designsystem.component.ErrorState
import com.cephcoding.easydrop.core.designsystem.component.LoadingState
import com.cephcoding.easydrop.core.designsystem.component.PhaseCrossfade
import com.cephcoding.easydrop.media.toCoilModel
import org.koin.androidx.compose.koinViewModel

private const val MIN_ZOOM_SCALE = 1f
private const val MAX_ZOOM_SCALE = 5f
private const val DOUBLE_TAP_ZOOM_SCALE = 2.5f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageViewerScreen(
    transferId: String,
    onBack: () -> Unit,
    viewModel: ImageViewerViewModel = koinViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(transferId) { viewModel.observe(transferId) }

    Scaffold(
        containerColor = Color.Black,
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.navigate_back),
                            tint = Color.White
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        }
    ) { innerPadding ->
        PhaseCrossfade(state = uiState, phaseOf = { it::class }, label = "imageViewerState") { state ->
            when (state) {
                is MediaViewerUiState.Loading -> LoadingState(modifier = Modifier.fillMaxSize())
                is MediaViewerUiState.Unavailable -> ErrorState(
                    message = state.message,
                    modifier = Modifier.fillMaxSize()
                )
                is MediaViewerUiState.Content -> ZoomableImage(
                    model = state.mediaSource.toCoilModel(),
                    contentDescription = state.fileName,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
private fun ZoomableImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier
) {
    var scale by remember { mutableFloatStateOf(MIN_ZOOM_SCALE) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val context = LocalContext.current

    // Loaded full-screen and pinch-zoomable up to 5x, so this must request the image's real
    // resolution — Coil's default sizing decodes to the composable's on-screen size, which would
    // look blurry once zoomed in well short of the original detail.
    val request = remember(model) {
        ImageRequest.Builder(context)
            .data(model)
            .size(Size.ORIGINAL)
            .build()
    }

    Box(
        modifier = modifier
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val newScale = (scale * zoom).coerceIn(MIN_ZOOM_SCALE, MAX_ZOOM_SCALE)
                    scale = newScale
                    offset = if (newScale <= MIN_ZOOM_SCALE) Offset.Zero else offset + pan
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    if (scale > MIN_ZOOM_SCALE) {
                        scale = MIN_ZOOM_SCALE
                        offset = Offset.Zero
                    } else {
                        scale = DOUBLE_TAP_ZOOM_SCALE
                    }
                })
            }
    ) {
        AsyncImage(
            model = request,
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y
                )
        )
    }
}
