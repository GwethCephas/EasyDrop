package com.cephcoding.easydrop.core.network.discovery

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.cephcoding.easydrop.core.network.model.EASYDROP_PROTOCOL_VERSION
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

class NsdServiceAdvertiser(
    private val context: Context
) {
    private val nsdManager: NsdManager by lazy {
        context.getSystemService(Context.NSD_SERVICE) as NsdManager
    }

    private var registrationListener: NsdManager.RegistrationListener? = null

    suspend fun register(port: Int, deviceId: String, deviceName: String) {
        unregisterInternal()
        val serviceInfo = NsdServiceInfo().apply {
            serviceName = deviceId
            serviceType = EASYDROP_SERVICE_TYPE
            this.port = port
            setAttribute(TXT_DEVICE_ID, deviceId)
            setAttribute(TXT_DEVICE_NAME, deviceName)
            setAttribute(TXT_PROTOCOL_VERSION, EASYDROP_PROTOCOL_VERSION.toString())
        }
        suspendCancellableCoroutine<Unit> { continuation ->
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                    registrationListener = this
                    if (continuation.isActive) continuation.resume(Unit)
                }

                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(IllegalStateException("NSD registration failed: errorCode=$errorCode"))
                    }
                }

                override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
            }
            nsdManager.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    fun unregister() {
        unregisterInternal()
    }

    private fun unregisterInternal() {
        val listener = registrationListener ?: return
        registrationListener = null
        runCatching { nsdManager.unregisterService(listener) }
    }
}
