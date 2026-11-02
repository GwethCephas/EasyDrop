package com.cephcoding.easydrop.core.network.server

import com.cephcoding.easydrop.core.network.pairing.PairingSessionStore
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation

class EasyDropServer(
    private val sessionStore: PairingSessionStore,
    private val installers: List<ServerRouteInstaller> = emptyList()
) {
    private var server: EmbeddedServer<*, *>? = null

    suspend fun start(deviceId: String, deviceName: String, protocolVersion: Int): Int {
        check(server == null) { "Server already started" }
        val identity = ServerIdentity(deviceId, deviceName, protocolVersion)
        val instance = embeddedServer(CIO, port = 0) {
            install(ContentNegotiation) { json() }
            pairingRoutes(deviceId, deviceName, protocolVersion, sessionStore)
            installers.forEach { with(it) { install(identity) } }
        }
        instance.start(wait = false)
        server = instance
        return instance.engine.resolvedConnectors().first().port
    }

    fun stop() {
        server?.stop(gracePeriodMillis = 1_000, timeoutMillis = 2_000)
        server = null
    }
}
