package tw.kevinzhang.newshub.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import tw.kevinzhang.marketplace.VerifiedRepositoryTrustConsumer
import javax.inject.Singleton

/** The extension loader no longer consumes repository trust metadata; marketplace snapshots are ignored. */
@Module
@InstallIn(SingletonComponent::class)
object ExtensionTrustModule {
    @Provides
    @Singleton
    fun provideVerifiedRepositoryTrustConsumer(): VerifiedRepositoryTrustConsumer =
        VerifiedRepositoryTrustConsumer { }
}
