package com.cephcoding.easydrop.permission

import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

private const val LOCAL_NETWORK_PERMISSION_SDK = 37
private const val ACCESS_LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

data class LocalNetworkPermissionState(val isGranted: Boolean, val request: () -> Unit)

@Composable
fun rememberLocalNetworkPermissionState(): LocalNetworkPermissionState {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < LOCAL_NETWORK_PERMISSION_SDK ||
                ContextCompat.checkSelfPermission(context, ACCESS_LOCAL_NETWORK_PERMISSION) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
        granted = isGranted
    }

    return LocalNetworkPermissionState(
        isGranted = granted,
        request = {
            if (Build.VERSION.SDK_INT >= LOCAL_NETWORK_PERMISSION_SDK) {
                launcher.launch(ACCESS_LOCAL_NETWORK_PERMISSION)
            } else {
                granted = true
            }
        }
    )
}
