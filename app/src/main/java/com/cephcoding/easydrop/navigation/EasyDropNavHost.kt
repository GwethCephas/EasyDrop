package com.cephcoding.easydrop.navigation

import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.cephcoding.easydrop.core.designsystem.theme.EasyDropMotion
import com.cephcoding.easydrop.core.transfer.model.Transfer
import com.cephcoding.easydrop.core.transfer.model.TransferDirection
import com.cephcoding.easydrop.core.transfer.model.TransferState
import com.cephcoding.easydrop.core.transfer.model.resolveMediaSource
import com.cephcoding.easydrop.feature.comingsoon.ComingSoonScreen
import com.cephcoding.easydrop.feature.fileselection.FileSelectionScreen
import com.cephcoding.easydrop.feature.home.HomeScreen
import com.cephcoding.easydrop.feature.manualconnect.ManualConnectScreen
import com.cephcoding.easydrop.feature.mediaviewer.ImageViewerScreen
import com.cephcoding.easydrop.feature.mediaviewer.VideoPlayerScreen
import com.cephcoding.easydrop.feature.nearbydevices.NearbyDevicesScreen
import com.cephcoding.easydrop.feature.pairing.PairingScreen
import com.cephcoding.easydrop.feature.receive.ReceiveModeScreen
import com.cephcoding.easydrop.feature.splash.SplashScreen
import com.cephcoding.easydrop.feature.transferdetail.TransferDetailScreen
import com.cephcoding.easydrop.feature.transfermanager.TransferManagerScreen
import com.cephcoding.easydrop.media.toExternalViewUri

/**
 * Completed, previewable media (image/video) opens its viewer directly; a completed non-media file
 * (PDF/other) opens via the system's own viewer app, re-wrapped through [toExternalViewUri] so a
 * RECEIVE transfer's private staging file is shareable. Anything not yet resolvable this way
 * (in-progress, failed, or an external viewer that fails to launch) falls back to Transfer Detail,
 * which is the only place pause/resume/cancel/save still live.
 */
private fun openTransfer(transfer: Transfer, navController: NavHostController, context: Context) {
    val mimeType = transfer.metadata.mimeType
    val isImage = mimeType.startsWith("image/")
    val isVideo = mimeType.startsWith("video/")
    val isPreviewable = transfer.direction == TransferDirection.SEND || transfer.state == TransferState.COMPLETED

    when {
        isPreviewable && isImage -> navController.navigate(EasyDropDestination.ImageViewer(transfer.transferId))
        isPreviewable && isVideo -> navController.navigate(EasyDropDestination.VideoPlayer(transfer.transferId))
        isPreviewable -> {
            val uri = transfer.resolveMediaSource().toExternalViewUri(context)
            val opened = uri != null && runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, mimeType)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                )
            }.isSuccess
            if (!opened) navController.navigate(EasyDropDestination.TransferDetail(transfer.transferId))
        }
        else -> navController.navigate(EasyDropDestination.TransferDetail(transfer.transferId))
    }
}

@Composable
fun EasyDropNavHost(
    navController: NavHostController = rememberNavController()
) {
    val context = LocalContext.current
    val fadeSpec = tween<Float>(durationMillis = EasyDropMotion.STANDARD_MILLIS)
    val offsetSpec = tween<IntOffset>(durationMillis = EasyDropMotion.STANDARD_MILLIS)

    NavHost(
        navController = navController,
        startDestination = EasyDropDestination.Splash,
        enterTransition = {
            if (initialState.destination.hasRoute<EasyDropDestination.Splash>()) {
                fadeIn(animationSpec = fadeSpec)
            } else {
                slideInHorizontally(animationSpec = offsetSpec) { it / 4 } + fadeIn(animationSpec = fadeSpec)
            }
        },
        exitTransition = {
            slideOutHorizontally(animationSpec = offsetSpec) { -it / 4 } + fadeOut(animationSpec = fadeSpec)
        },
        popEnterTransition = {
            slideInHorizontally(animationSpec = offsetSpec) { -it / 4 } + fadeIn(animationSpec = fadeSpec)
        },
        popExitTransition = {
            slideOutHorizontally(animationSpec = offsetSpec) { it / 4 } + fadeOut(animationSpec = fadeSpec)
        }
    ) {
        composable<EasyDropDestination.Splash> {
            SplashScreen(
                onFinished = {
                    navController.navigate(EasyDropDestination.Home) {
                        popUpTo(EasyDropDestination.Splash) { inclusive = true }
                    }
                }
            )
        }
        composable<EasyDropDestination.Home> {
            HomeScreen(
                onNavigateToFeature = { feature ->
                    when (feature) {
                        HomeFeature.NEARBY_DEVICES, HomeFeature.SEND -> navController.navigate(EasyDropDestination.NearbyDevices)
                        HomeFeature.RECEIVE -> navController.navigate(EasyDropDestination.ReceiveMode)
                        HomeFeature.TRANSFER_ACTIVITY -> navController.navigate(EasyDropDestination.TransferManager)
                    }
                },
                onTransferSelected = { transfer -> openTransfer(transfer, navController, context) }
            )
        }
        composable<EasyDropDestination.ComingSoon> { backStackEntry ->
            val destination = backStackEntry.toRoute<EasyDropDestination.ComingSoon>()
            ComingSoonScreen(
                feature = destination.feature,
                onBack = { navController.popBackStack() }
            )
        }
        composable<EasyDropDestination.NearbyDevices> {
            NearbyDevicesScreen(
                onBack = { navController.popBackStack() },
                onDeviceSelected = { device ->
                    navController.navigate(
                        EasyDropDestination.Pairing(
                            host = device.host,
                            port = device.port,
                            knownDeviceName = device.deviceName,
                            knownDeviceId = device.deviceId
                        )
                    )
                },
                onManualConnect = { navController.navigate(EasyDropDestination.ManualConnect) }
            )
        }
        composable<EasyDropDestination.ReceiveMode> {
            ReceiveModeScreen(
                onBack = { navController.popBackStack() },
                onViewTransfers = { navController.navigate(EasyDropDestination.TransferManager) }
            )
        }
        composable<EasyDropDestination.ManualConnect> {
            ManualConnectScreen(
                onBack = { navController.popBackStack() },
                onConnect = { host, port ->
                    navController.navigate(EasyDropDestination.Pairing(host = host, port = port))
                }
            )
        }
        composable<EasyDropDestination.Pairing> { backStackEntry ->
            val destination = backStackEntry.toRoute<EasyDropDestination.Pairing>()
            PairingScreen(
                host = destination.host,
                port = destination.port,
                knownDeviceName = destination.knownDeviceName,
                onBack = { navController.popBackStack() },
                onPaired = { sessionId, peerDeviceName ->
                    navController.navigate(EasyDropDestination.FileSelection(sessionId, peerDeviceName)) {
                        popUpTo(EasyDropDestination.Home)
                    }
                }
            )
        }
        composable<EasyDropDestination.FileSelection> { backStackEntry ->
            val destination = backStackEntry.toRoute<EasyDropDestination.FileSelection>()
            FileSelectionScreen(
                sessionId = destination.sessionId,
                peerDeviceName = destination.peerDeviceName,
                onBack = { navController.popBackStack() },
                onSent = {
                    navController.navigate(EasyDropDestination.TransferManager) {
                        popUpTo(EasyDropDestination.Home)
                    }
                }
            )
        }
        composable<EasyDropDestination.TransferManager> {
            TransferManagerScreen(
                onBack = { navController.popBackStack() },
                onTransferSelected = { transfer -> openTransfer(transfer, navController, context) }
            )
        }
        composable<EasyDropDestination.TransferDetail> { backStackEntry ->
            val destination = backStackEntry.toRoute<EasyDropDestination.TransferDetail>()
            TransferDetailScreen(
                transferId = destination.transferId,
                onBack = { navController.popBackStack() },
                onOpenImageViewer = { id -> navController.navigate(EasyDropDestination.ImageViewer(id)) },
                onOpenVideoPlayer = { id -> navController.navigate(EasyDropDestination.VideoPlayer(id)) }
            )
        }
        composable<EasyDropDestination.ImageViewer> { backStackEntry ->
            val destination = backStackEntry.toRoute<EasyDropDestination.ImageViewer>()
            ImageViewerScreen(
                transferId = destination.transferId,
                onBack = { navController.popBackStack() }
            )
        }
        composable<EasyDropDestination.VideoPlayer> { backStackEntry ->
            val destination = backStackEntry.toRoute<EasyDropDestination.VideoPlayer>()
            VideoPlayerScreen(
                transferId = destination.transferId,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
