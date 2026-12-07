package com.cephcoding.easydrop.di

import com.cephcoding.easydrop.media.MediaSourceResolver
import com.cephcoding.easydrop.media.ThumbnailRepository
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

val mediaModule = module {
    singleOf(::ThumbnailRepository)
    singleOf(::MediaSourceResolver)
}
