package com.cephcoding.easydrop.core.network.server

import io.ktor.server.application.Application

data class ServerIdentity(val deviceId: String, val deviceName: String, val protocolVersion: Int)

/**
 * Extension seam so other modules (e.g. :core:transfer) can register their own routes on the
 * single embedded [EasyDropServer] without :core:network knowing they exist. Multiple installers
 * are collected by Koin via `getAll<ServerRouteInstaller>()`.
 */
fun interface ServerRouteInstaller {
    fun Application.install(identity: ServerIdentity)
}
