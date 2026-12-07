package com.cephcoding.easydrop.di

import android.content.Context
import com.cephcoding.easydrop.core.datastore.datastoreModule
import com.cephcoding.easydrop.core.network.di.networkModule
import com.cephcoding.easydrop.core.transfer.di.transferModule
import io.ktor.client.engine.HttpClientEngine
import org.junit.Test
import org.koin.dsl.module
import org.koin.test.verify.verify

class AppModuleKoinTest {

    // verify() reflects constructors only — lambda-declared singles (including EasyDropServer,
    // TransferEngine, and the Room EasyDropDatabase/TransferDao bindings — all lambda-declared for
    // exactly this reason) aren't introspected. It still recursively walks every type reachable as
    // a constructor parameter for anything declared via singleOf/factoryOf, including HttpClient's
    // own constructor, so HttpClientEngine (satisfied internally by the CIO engine lambda) needs
    // listing too.
    @Test
    fun `ViewModel constructor dependencies are declared in the Koin graph`() {
        module { includes(datastoreModule, networkModule, transferModule, mediaModule, appModule) }.verify(
            extraTypes = listOf(Context::class, HttpClientEngine::class)
        )
    }
}
