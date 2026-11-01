package com.cephcoding.easydrop.navigation

import androidx.annotation.Keep
import androidx.annotation.StringRes
import com.cephcoding.easydrop.R

@Keep
enum class HomeFeature(
    @param:StringRes val titleRes: Int,
    @param:StringRes val subtitleRes: Int
) {
    SEND(R.string.home_send_title, R.string.home_send_subtitle),
    RECEIVE(R.string.home_receive_title, R.string.home_receive_subtitle),
    NEARBY_DEVICES(R.string.home_devices_title, R.string.home_devices_subtitle),
    TRANSFER_ACTIVITY(R.string.home_transfer_title, R.string.home_transfer_subtitle)
}
