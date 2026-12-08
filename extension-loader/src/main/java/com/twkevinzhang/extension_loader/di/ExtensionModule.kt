package com.twkevinzhang.extension_loader.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import com.twkevinzhang.extension_loader.ExtensionLoader
import com.twkevinzhang.extension_loader.ExtensionLoaderImpl
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class ExtensionModule {

    @Binds
    @Singleton
    abstract fun bindExtensionLoader(impl: ExtensionLoaderImpl): ExtensionLoader
}
