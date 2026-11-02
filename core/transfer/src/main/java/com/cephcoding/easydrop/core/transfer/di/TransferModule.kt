package com.cephcoding.easydrop.core.transfer.di

import android.content.Context
import androidx.room.Room
import com.cephcoding.easydrop.core.network.server.ServerRouteInstaller
import com.cephcoding.easydrop.core.transfer.client.TransferHttpClient
import com.cephcoding.easydrop.core.transfer.data.EasyDropDatabase
import com.cephcoding.easydrop.core.transfer.data.RoomTransferRepository
import com.cephcoding.easydrop.core.transfer.data.TransferReconciler
import com.cephcoding.easydrop.core.transfer.data.TransferRepository
import com.cephcoding.easydrop.core.transfer.engine.ChunkReceiver
import com.cephcoding.easydrop.core.transfer.engine.ChunkSender
import com.cephcoding.easydrop.core.transfer.engine.PeerSessionRegistry
import com.cephcoding.easydrop.core.transfer.engine.TransferEngine
import com.cephcoding.easydrop.core.transfer.engine.TransferVerifier
import com.cephcoding.easydrop.core.transfer.io.ContentResolverTransferSourceReader
import com.cephcoding.easydrop.core.transfer.io.FileSystemTransferStaging
import com.cephcoding.easydrop.core.transfer.io.TransferSourceReader
import com.cephcoding.easydrop.core.transfer.io.TransferStaging
import com.cephcoding.easydrop.core.transfer.server.TransferRouteInstaller
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

val transferModule = module {
    single {
        Room.databaseBuilder(get<Context>(), EasyDropDatabase::class.java, "easydrop_transfers.db").build()
    }
    single { get<EasyDropDatabase>().transferDao() }

    single<TransferRepository> { RoomTransferRepository(get()) }
    single<TransferStaging> { FileSystemTransferStaging(get()) }
    single<TransferSourceReader> { ContentResolverTransferSourceReader(get()) }

    singleOf(::TransferReconciler)
    singleOf(::PeerSessionRegistry)
    singleOf(::ChunkReceiver)
    singleOf(::ChunkSender)
    singleOf(::TransferVerifier)
    singleOf(::TransferHttpClient)
    // Lambda form, not singleOf — TransferEngine's `tuning`/`externalScope` params have Kotlin
    // defaults that singleOf's constructor-reference DSL doesn't respect (it resolves every
    // parameter via get(), defaults or not), and there's no CoroutineScope binding to satisfy
    // that. Same reasoning as PairingSessionStore's lambda registration in :core:network.
    single { TransferEngine(get(), get(), get(), get(), get(), get()) }

    single<ServerRouteInstaller> { TransferRouteInstaller(get(), get(), get(), get(), get()) }
}
