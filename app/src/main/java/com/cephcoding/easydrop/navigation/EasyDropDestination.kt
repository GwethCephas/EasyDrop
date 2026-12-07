package com.cephcoding.easydrop.navigation

import kotlinx.serialization.Serializable

sealed interface EasyDropDestination {
    @Serializable
    data object Splash : EasyDropDestination

    @Serializable
    data object Home : EasyDropDestination

    @Serializable
    data class ComingSoon(val feature: HomeFeature) : EasyDropDestination

    @Serializable
    data object NearbyDevices : EasyDropDestination

    @Serializable
    data object ReceiveMode : EasyDropDestination

    @Serializable
    data object ManualConnect : EasyDropDestination

    @Serializable
    data class Pairing(
        val host: String,
        val port: Int,
        val knownDeviceName: String? = null,
        val knownDeviceId: String? = null
    ) : EasyDropDestination

    @Serializable
    data class FileSelection(val sessionId: String, val peerDeviceName: String) : EasyDropDestination

    @Serializable
    data object TransferManager : EasyDropDestination

    @Serializable
    data class TransferDetail(val transferId: String) : EasyDropDestination

    @Serializable
    data class ImageViewer(val transferId: String) : EasyDropDestination

    @Serializable
    data class VideoPlayer(val transferId: String) : EasyDropDestination
}
