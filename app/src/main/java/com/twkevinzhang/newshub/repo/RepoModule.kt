package com.twkevinzhang.newshub.repo

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import com.twkevinzhang.marketplace.RepositoryCredentialProvider
import com.twkevinzhang.marketplace.RepositoryCredentialStore

@Module
@InstallIn(SingletonComponent::class)
abstract class RepoModule {
    @Binds
    @Singleton
    abstract fun bindRepoRepository(impl: RepoRepositoryImpl): RepoRepository

    @Binds
    @Singleton
    abstract fun bindRepositoryCredentialStore(
        impl: AccountRepositoryCredentialStore,
    ): RepositoryCredentialStore

    @Binds
    @Singleton
    abstract fun bindRepositoryCredentialProvider(
        impl: AccountRepositoryCredentialStore,
    ): RepositoryCredentialProvider
}
