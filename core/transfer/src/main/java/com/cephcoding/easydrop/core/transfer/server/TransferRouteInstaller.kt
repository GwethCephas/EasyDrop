package com.cephcoding.easydrop.core.transfer.server

import com.cephcoding.easydrop.core.network.pairing.PairingSessionStore
import com.cephcoding.easydrop.core.network.server.ServerIdentity
import com.cephcoding.easydrop.core.network.server.ServerRouteInstaller
import com.cephcoding.easydrop.core.transfer.data.TransferRepository
import com.cephcoding.easydrop.core.transfer.engine.ChunkReceiver
import com.cephcoding.easydrop.core.transfer.engine.TransferVerifier
import com.cephcoding.easydrop.core.transfer.io.TransferStaging
import io.ktor.server.application.Application

class TransferRouteInstaller(
    private val sessionStore: PairingSessionStore,
    private val repository: TransferRepository,
    private val staging: TransferStaging,
    private val chunkReceiver: ChunkReceiver,
    private val verifier: TransferVerifier
) : ServerRouteInstaller {

    override fun Application.install(identity: ServerIdentity) {
        val authenticator = TransferAuthenticator(sessionStore, repository)
        transferRoutes(authenticator, repository, staging, chunkReceiver, verifier, identity.protocolVersion)
    }
}
