package com.twkevinzhang.newshub.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import com.twkevinzhang.newshub.auth.oauth.OAuthProviderAdapter
import com.twkevinzhang.newshub.auth.oauth.OAuth1ProviderAdapter
import com.twkevinzhang.newshub.auth.oauth.PlurkOAuth1ProviderAdapter
import com.twkevinzhang.newshub.auth.oauth.RedditOAuthProviderAdapter

@Module
@InstallIn(SingletonComponent::class)
abstract class OAuthModule {
    @Binds
    @IntoSet
    abstract fun bindRedditOAuthProvider(adapter: RedditOAuthProviderAdapter): OAuthProviderAdapter

    @Binds
    @IntoSet
    abstract fun bindPlurkOAuth1Provider(adapter: PlurkOAuth1ProviderAdapter): OAuth1ProviderAdapter
}
