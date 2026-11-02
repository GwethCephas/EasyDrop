package com.cephcoding.easydrop.di

import android.content.Context
import com.cephcoding.easydrop.core.datastore.datastoreModule
import com.cephcoding.easydrop.core.network.di.networkModule
import io.ktor.client.engine.HttpClientEngine
import org.junit.Test
import org.koin.dsl.module
import org.koin.test.verify.verify

class AppModuleKoinTest {

    // verify() reflects constructors only — lambda-declared singles aren't introspected. It still
    // recursively walks every type reachable as a constructor parameter, including HttpClient's own
    // constructor, so HttpClientEngine (satisfied internally by the CIO engine lambda) needs listing too.
    @Test
    fun `ViewModel constructor dependencies are declared in the Koin graph`() {
        module { includes(datastoreModule, networkModule, appModule) }.verify(
            extraTypes = listOf(Context::class, HttpClientEngine::class)
        )
    }
}
