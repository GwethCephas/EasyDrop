package com.cephcoding.easydrop.di

import android.content.Context
import com.cephcoding.easydrop.core.datastore.datastoreModule
import org.junit.Test
import org.koin.dsl.module
import org.koin.test.verify.verify

class AppModuleKoinTest {

    // verify() reflects constructors only — lambda-declared singles aren't introspected.
    @Test
    fun `HomeViewModel constructor dependencies are declared in the Koin graph`() {
        module { includes(datastoreModule, appModule) }.verify(
            extraTypes = listOf(Context::class)
        )
    }
}
