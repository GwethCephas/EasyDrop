package com.cephcoding.easydrop.core.network.di

import android.content.Context
import com.cephcoding.easydrop.core.network.client.PairingHttpClient
import com.cephcoding.easydrop.core.network.connection.InitiatorConnectionSession
import com.cephcoding.easydrop.core.network.connection.ResponderConnectionSession
import com.cephcoding.easydrop.core.network.discovery.DeviceDiscoveryRepository
import com.cephcoding.easydrop.core.network.discovery.NsdDeviceDiscoveryRepository
import com.cephcoding.easydrop.core.network.discovery.NsdServiceAdvertiser
import com.cephcoding.easydrop.core.network.pairing.PairingSessionStore
import com.cephcoding.easydrop.core.network.server.EasyDropServer
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

val networkModule = module {
    single<DeviceDiscoveryRepository> { NsdDeviceDiscoveryRepository(get<Context>()) }
    single { NsdServiceAdvertiser(get<Context>()) }
    single { PairingSessionStore() }
    single { EasyDropServer(sessionStore = get(), installers = getAll()) }

    single {
        HttpClient(CIO) {
            install(ContentNegotiation) { json() }
        }
    }
    singleOf(::PairingHttpClient)

    singleOf(::ResponderConnectionSession)
    factoryOf(::InitiatorConnectionSession)
}
