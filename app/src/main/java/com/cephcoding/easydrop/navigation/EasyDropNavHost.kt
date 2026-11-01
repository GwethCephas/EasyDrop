package com.cephcoding.easydrop.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.cephcoding.easydrop.feature.comingsoon.ComingSoonScreen
import com.cephcoding.easydrop.feature.home.HomeScreen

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
                    navController.navigate(EasyDropDestination.ComingSoon(feature))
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
    }
}
