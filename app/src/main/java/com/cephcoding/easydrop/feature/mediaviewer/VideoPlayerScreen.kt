package com.cephcoding.easydrop.feature.mediaviewer

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.PlayerSurface
import com.cephcoding.easydrop.R
import com.cephcoding.easydrop.core.designsystem.component.ErrorState
import com.cephcoding.easydrop.core.designsystem.component.LoadingState
import com.cephcoding.easydrop.core.designsystem.component.PhaseCrossfade
import com.cephcoding.easydrop.core.designsystem.theme.EasyDropSpacing
import com.cephcoding.easydrop.media.toCoilModel
import java.io.File
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel

private const val CONTROLS_AUTO_HIDE_DELAY_MS = 3_000L
private const val POSITION_POLL_INTERVAL_MS = 200L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoPlayerScreen(
    transferId: String,
    onBack: () -> Unit,
    viewModel: VideoPlayerViewModel = koinViewModel()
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
        PhaseCrossfade(state = uiState, phaseOf = { it::class }, label = "videoPlayerState") { state ->
            when (state) {
                is MediaViewerUiState.Loading -> LoadingState(modifier = Modifier.fillMaxSize())
                is MediaViewerUiState.Unavailable -> ErrorState(
                    message = state.message,
                    modifier = Modifier.fillMaxSize()
                )
                is MediaViewerUiState.Content -> VideoPlayerContent(
                    model = state.mediaSource.toCoilModel(),
                    modifier = Modifier.fillMaxSize().padding(innerPadding)
                )
            }
        }
    }
}

private fun mediaUriFrom(model: Any?): Uri? = when (model) {
    is Uri -> model
    is File -> Uri.fromFile(model)
    else -> null
}

@Composable
private fun VideoPlayerContent(model: Any?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var savedPositionMs by rememberSaveable { mutableLongStateOf(0L) }

    val player = remember(model) {
        ExoPlayer.Builder(context).build().apply {
            val uri = mediaUriFrom(model)
            if (uri != null) {
                setMediaItem(MediaItem.fromUri(uri))
                prepare()
                seekTo(savedPositionMs)
                playWhenReady = true
            }
        }
    }

    DisposableEffect(player) {
        onDispose {
            savedPositionMs = player.currentPosition
            player.release()
        }
    }

    var isPlaying by remember { mutableStateOf(player.isPlaying) }
    var isBuffering by remember { mutableStateOf(true) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var positionMs by remember { mutableLongStateOf(player.currentPosition) }
    var playbackErrorMessage by remember { mutableStateOf<String?>(null) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    durationMs = player.duration.coerceAtLeast(0L)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                playbackErrorMessage = error.message ?: "Unable to play this video"
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    LaunchedEffect(player, isPlaying) {
        while (isPlaying) {
            positionMs = player.currentPosition
            delay(POSITION_POLL_INTERVAL_MS)
        }
    }

    var controlsVisible by remember { mutableStateOf(true) }
    LaunchedEffect(isPlaying, controlsVisible, positionMs) {
        if (isPlaying && controlsVisible) {
            delay(CONTROLS_AUTO_HIDE_DELAY_MS)
            controlsVisible = false
        }
    }

    Box(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures(onTap = { controlsVisible = !controlsVisible })
            }
    ) {
        PlayerSurface(player = player, modifier = Modifier.fillMaxSize())

        if (isBuffering && playbackErrorMessage == null) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = Color.White
            )
        }

        playbackErrorMessage?.let { message ->
            ErrorState(message = message, modifier = Modifier.fillMaxSize())
        }

        AnimatedVisibility(
            visible = controlsVisible && playbackErrorMessage == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            VideoControls(
                isPlaying = isPlaying,
                positionMs = positionMs,
                durationMs = durationMs,
                onPlayPause = {
                    controlsVisible = true
                    if (player.isPlaying) player.pause() else player.play()
                },
                onSeek = { newPositionMs ->
                    coroutineScope.launch {
                        player.seekTo(newPositionMs)
                        positionMs = newPositionMs
                    }
                }
            )
        }
    }
}

@Composable
private fun VideoControls(
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    onPlayPause: () -> Unit,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var dragPositionMs by remember { mutableFloatStateOf(-1f) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.6f))
            .padding(horizontal = EasyDropSpacing.medium, vertical = EasyDropSpacing.small)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onPlayPause) {
                Icon(
                    imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = Color.White
                )
            }
            Text(
                text = formatPlaybackTime(if (dragPositionMs >= 0f) dragPositionMs.toLong() else positionMs),
                color = Color.White
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Slider(
                value = (if (dragPositionMs >= 0f) dragPositionMs else positionMs.toFloat())
                    .coerceIn(0f, durationMs.toFloat().coerceAtLeast(0f)),
                valueRange = 0f..durationMs.toFloat().coerceAtLeast(0f),
                onValueChange = { dragPositionMs = it },
                onValueChangeFinished = {
                    val target = dragPositionMs
                    dragPositionMs = -1f
                    if (target >= 0f) onSeek(target.toLong())
                },
                colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White),
                modifier = Modifier.weight(1f)
            )
            Text(text = formatPlaybackTime(durationMs), color = Color.White)
        }
    }
}

private fun formatPlaybackTime(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.getDefault(), "%d:%02d", minutes, seconds)
}
