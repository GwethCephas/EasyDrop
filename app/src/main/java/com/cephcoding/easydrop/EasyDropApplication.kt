package com.cephcoding.easydrop

import android.app.Application
import com.cephcoding.easydrop.di.appModule
import com.cephcoding.easydrop.core.datastore.datastoreModule
import com.cephcoding.easydrop.core.network.di.networkModule
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin

class EasyDropApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidLogger()
            androidContext(this@EasyDropApplication)
            modules(datastoreModule, networkModule, appModule)
        }
    }
}
