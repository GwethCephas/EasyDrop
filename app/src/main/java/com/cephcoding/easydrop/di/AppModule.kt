package com.cephcoding.easydrop.di

import com.cephcoding.easydrop.feature.home.HomeViewModel
import com.cephcoding.easydrop.feature.manualconnect.ManualConnectViewModel
import com.cephcoding.easydrop.feature.nearbydevices.NearbyDevicesViewModel
import com.cephcoding.easydrop.feature.pairing.PairingViewModel
import com.cephcoding.easydrop.feature.receive.ReceiveModeViewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

val appModule = module {
    viewModelOf(::HomeViewModel)
    viewModelOf(::NearbyDevicesViewModel)
    viewModelOf(::ReceiveModeViewModel)
    viewModelOf(::PairingViewModel)
    viewModelOf(::ManualConnectViewModel)
}
