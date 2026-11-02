package com.cephcoding.easydrop.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.cephcoding.easydrop.feature.comingsoon.ComingSoonScreen
import com.cephcoding.easydrop.feature.fileselection.FileSelectionScreen
import com.cephcoding.easydrop.feature.home.HomeScreen
import com.cephcoding.easydrop.feature.manualconnect.ManualConnectScreen
import com.cephcoding.easydrop.feature.nearbydevices.NearbyDevicesScreen
import com.cephcoding.easydrop.feature.pairing.PairingScreen
import com.cephcoding.easydrop.feature.receive.ReceiveModeScreen
import com.cephcoding.easydrop.feature.transferdetail.TransferDetailScreen
import com.cephcoding.easydrop.feature.transfermanager.TransferManagerScreen

@Composable
fun EasyDropNavHost(
    navController: NavHostController = rememberNavController()
) {
    NavHost(
        navController = navController,
        startDestination = EasyDropDestination.Home
    ) {
        composable<EasyDropDestination.Home> {
            HomeScreen(
                onNavigateToFeature = { feature ->
                    when (feature) {
                        HomeFeature.NEARBY_DEVICES, HomeFeature.SEND -> navController.navigate(EasyDropDestination.NearbyDevices)
                        HomeFeature.RECEIVE -> navController.navigate(EasyDropDestination.ReceiveMode)
                        HomeFeature.TRANSFER_ACTIVITY -> navController.navigate(EasyDropDestination.TransferManager)
                    }
                }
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
                onTransferSelected = { transferId ->
                    navController.navigate(EasyDropDestination.TransferDetail(transferId))
                }
            )
        }
        composable<EasyDropDestination.TransferDetail> { backStackEntry ->
            val destination = backStackEntry.toRoute<EasyDropDestination.TransferDetail>()
            TransferDetailScreen(
                transferId = destination.transferId,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
