package com.cephcoding.easydrop.navigation

import kotlinx.serialization.Serializable

sealed interface EasyDropDestination {
    @Serializable
    data object Home : EasyDropDestination

    @Serializable
    data class ComingSoon(val feature: HomeFeature) : EasyDropDestination
}
