package com.cephcoding.easydrop

import android.app.Application
import com.cephcoding.easydrop.di.appModule
import com.cephcoding.easydrop.di.mediaModule
import com.cephcoding.easydrop.core.datastore.datastoreModule
import com.cephcoding.easydrop.core.network.di.networkModule
import com.cephcoding.easydrop.core.transfer.di.transferModule
import com.cephcoding.easydrop.core.transfer.engine.TransferEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin

class EasyDropApplication : Application() {

    private val _isReady = MutableStateFlow(false)
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidLogger()
            androidContext(this@EasyDropApplication)
            modules(datastoreModule, networkModule, transferModule, mediaModule, appModule)
        }
        // Must complete before any transfer is allowed to resume — reconciles persisted state
        // against what's actually on disk after a possible crash/process death.
        CoroutineScope(Dispatchers.Default).launch {
            get<TransferEngine>().initialize()
            _isReady.value = true
        }
    }
}
