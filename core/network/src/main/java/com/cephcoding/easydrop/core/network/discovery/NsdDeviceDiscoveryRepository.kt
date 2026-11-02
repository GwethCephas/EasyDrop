package com.cephcoding.easydrop.core.network.discovery

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.cephcoding.easydrop.core.network.model.DiscoveredDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

const val EASYDROP_SERVICE_TYPE = "_easydrop._tcp."
internal const val TXT_DEVICE_ID = "deviceId"
internal const val TXT_DEVICE_NAME = "deviceName"
internal const val TXT_PROTOCOL_VERSION = "protocolVersion"

class NsdDeviceDiscoveryRepository(
    private val context: Context
) : DeviceDiscoveryRepository {

    private val nsdManager: NsdManager by lazy {
        context.getSystemService(Context.NSD_SERVICE) as NsdManager
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val state = MutableStateFlow<Map<String, DiscoveredDevice>>(emptyMap())
    override val devices: Flow<List<DiscoveredDevice>> = state.map { it.values.toList() }

    private val resolveQueue = Channel<NsdServiceInfo>(Channel.UNLIMITED)
    private var resolveWorker: Job? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null

    override fun start() {
        if (discoveryListener != null) return

        resolveWorker = scope.launch {
            for (serviceInfo in resolveQueue) {
                resolveOne(serviceInfo)
            }
        }

        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                discoveryListener = null
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                resolveQueue.trySend(serviceInfo)
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                state.update { it - serviceInfo.serviceName }
            }
        }
        discoveryListener = listener
        nsdManager.discoverServices(EASYDROP_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
    }

    override fun stop() {
        val listener = discoveryListener
        discoveryListener = null
        if (listener != null) {
            runCatching { nsdManager.stopServiceDiscovery(listener) }
        }
        resolveWorker?.cancel()
        resolveWorker = null
        state.value = emptyMap()
    }

    @Suppress("DEPRECATION") // resolveService is deprecated at API 34+; kept for minSdk 24 compatibility.
    private suspend fun resolveOne(serviceInfo: NsdServiceInfo) {
        val resolved = suspendCancellableCoroutine<NsdServiceInfo?> { continuation ->
            nsdManager.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    continuation.resume(null)
                }

                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    continuation.resume(serviceInfo)
                }
            })
        }
        val device = resolved?.toDiscoveredDeviceOrNull() ?: return
        state.update { it + (device.serviceName to device) }
    }
}

@Suppress("DEPRECATION") // NsdServiceInfo.host (singular) is deprecated at API 34+ in favor of hostAddresses; kept for minSdk 24 compatibility.
private fun NsdServiceInfo.toDiscoveredDeviceOrNull(): DiscoveredDevice? {
    val resolvedHost = host?.hostAddress ?: return null
    val deviceId = attributes[TXT_DEVICE_ID]?.toString(Charsets.UTF_8) ?: return null
    val deviceName = attributes[TXT_DEVICE_NAME]?.toString(Charsets.UTF_8) ?: return null
    val protocolVersion = attributes[TXT_PROTOCOL_VERSION]?.toString(Charsets.UTF_8)?.toIntOrNull() ?: return null
    return DiscoveredDevice(
        serviceName = serviceName,
        deviceId = deviceId,
        deviceName = deviceName,
        host = resolvedHost,
        port = port,
        protocolVersion = protocolVersion
    )
}
