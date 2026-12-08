package com.twkevinzhang.newshub.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import com.twkevinzhang.newshub.BuildConfig
import com.twkevinzhang.newshub.github.*
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import com.twkevinzhang.newshub.repo.RepoRepository
import com.twkevinzhang.newshub.repo.RepositoryAccessStatusStore
import com.twkevinzhang.marketplace.MarketplaceRepository

@Module
@InstallIn(SingletonComponent::class)
object GitHubRepositoryModule {
    @Provides @Singleton fun http() = GitHubHttp(OkHttpClient())
    @Provides @Singleton fun catalog(http: GitHubHttp) = GitHubRepositoryCatalog(http)
    @Provides @Singleton fun oauth(http: GitHubHttp) = GitHubOAuthClient(http, BuildConfig.GITHUB_OAUTH_CLIENT_ID)
    @Provides @Singleton fun vault(@ApplicationContext context: Context): GitHubAccountStorage = GitHubAccountVault(context)
    @Provides @Singleton fun session(oauth: GitHubOAuthClient, catalog: GitHubRepositoryCatalog, vault: GitHubAccountStorage) =
        GitHubAccountSession(oauth, catalog, vault)
    @Provides @Singleton fun monitor(@ApplicationScope scope: CoroutineScope, session: GitHubAccountSession,
        repo: RepoRepository, marketplace: MarketplaceRepository, catalog: GitHubRepositoryCatalog,
        statuses: RepositoryAccessStatusStore) = GitHubRepositoryAccessMonitor(scope, session.state,
        repo.getRepositoryDomains(), session::currentCredential, { domain, token ->
            val identity = catalog.getAccount(token)
            check(identity.id == session.state.value.account?.id)
            marketplace.validateRepository(domain, token)
        }, statuses)
}
