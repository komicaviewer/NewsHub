package com.twkevinzhang.newshub.extension

import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import com.twkevinzhang.extension_loader.ExtensionLoader
import com.twkevinzhang.extension_loader.ExtensionManager
import com.twkevinzhang.newshub.auth.SourceSessionManager

/** Internal process boundary used by package broadcasts and instrumentation verification. */
@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface ExtensionManagementEntryPoint {
    fun manager(): ExtensionManager
    fun loader(): ExtensionLoader
    fun sessionManager(): SourceSessionManager
}
