package com.cephcoding.easydrop.di

import com.cephcoding.easydrop.feature.fileselection.FileSelectionViewModel
import com.cephcoding.easydrop.feature.home.HomeViewModel
import com.cephcoding.easydrop.feature.manualconnect.ManualConnectViewModel
import com.cephcoding.easydrop.feature.mediaviewer.ImageViewerViewModel
import com.cephcoding.easydrop.feature.mediaviewer.VideoPlayerViewModel
import com.cephcoding.easydrop.feature.nearbydevices.NearbyDevicesViewModel
import com.cephcoding.easydrop.feature.pairing.PairingViewModel
import com.cephcoding.easydrop.feature.receive.ReceiveModeViewModel
import com.cephcoding.easydrop.feature.transferdetail.TransferDetailViewModel
import com.cephcoding.easydrop.feature.transfermanager.TransferManagerViewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

val appModule = module {
    viewModelOf(::HomeViewModel)
    viewModelOf(::NearbyDevicesViewModel)
    viewModelOf(::ReceiveModeViewModel)
    viewModelOf(::PairingViewModel)
    viewModelOf(::ManualConnectViewModel)
    viewModelOf(::FileSelectionViewModel)
    viewModelOf(::TransferManagerViewModel)
    viewModelOf(::TransferDetailViewModel)
    viewModelOf(::ImageViewerViewModel)
    viewModelOf(::VideoPlayerViewModel)
}
