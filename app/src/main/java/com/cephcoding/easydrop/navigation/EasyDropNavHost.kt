package com.cephcoding.easydrop.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.cephcoding.easydrop.feature.comingsoon.ComingSoonScreen
import com.cephcoding.easydrop.feature.home.HomeScreen
import com.cephcoding.easydrop.feature.manualconnect.ManualConnectScreen
import com.cephcoding.easydrop.feature.nearbydevices.NearbyDevicesScreen
import com.cephcoding.easydrop.feature.pairing.PairingScreen
import com.cephcoding.easydrop.feature.receive.ReceiveModeScreen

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
                        HomeFeature.NEARBY_DEVICES -> navController.navigate(EasyDropDestination.NearbyDevices)
                        HomeFeature.RECEIVE -> navController.navigate(EasyDropDestination.ReceiveMode)
                        else -> navController.navigate(EasyDropDestination.ComingSoon(feature))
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
            ReceiveModeScreen(onBack = { navController.popBackStack() })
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
                onPaired = {
                    navController.popBackStack(EasyDropDestination.Home, inclusive = false)
                }
            )
        }
    }
}
