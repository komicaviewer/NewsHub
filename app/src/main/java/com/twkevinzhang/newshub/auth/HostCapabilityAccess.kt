package com.twkevinzhang.newshub.auth

import android.content.Context
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
interface SourceSessionManagerEntryPoint {
    fun sourceSessionManager(): SourceSessionManager
}

fun Context.sourceSessionManager(): SourceSessionManager =
    EntryPointAccessors.fromApplication(
        applicationContext,
        SourceSessionManagerEntryPoint::class.java,
    ).sourceSessionManager()
