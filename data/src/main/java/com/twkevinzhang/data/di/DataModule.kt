package com.twkevinzhang.data.di

import android.content.Context
import androidx.room.Room
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import com.twkevinzhang.data.AiCacheRepository
import com.twkevinzhang.data.CollectionRepository
import com.twkevinzhang.data.CollectionRepositoryImpl
import com.twkevinzhang.data.ReadingHistoryRepository
import com.twkevinzhang.data.RoomAiCacheRepository
import com.twkevinzhang.data.SavedPostRepository
import com.twkevinzhang.data.SourceIdentityRepository
import com.twkevinzhang.data.ThreadNovelModeRepository
import com.twkevinzhang.data.domain.AiDao
import com.twkevinzhang.data.domain.CollectionDao
import com.twkevinzhang.data.domain.CollectionDatabase
import com.twkevinzhang.data.domain.PostReadDao
import com.twkevinzhang.data.domain.ReadingHistoryDao
import com.twkevinzhang.data.domain.SavedPostDao
import com.twkevinzhang.data.domain.SourceIdentityDao
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {

    @Binds
    @Singleton
    abstract fun bindCollectionRepository(impl: CollectionRepositoryImpl): CollectionRepository

    @Binds
    @Singleton
    abstract fun bindReadingHistoryRepository(impl: CollectionRepositoryImpl): ReadingHistoryRepository

    @Binds
    @Singleton
    abstract fun bindSavedPostRepository(impl: CollectionRepositoryImpl): SavedPostRepository

    @Binds
    @Singleton
    abstract fun bindSourceIdentityRepository(impl: CollectionRepositoryImpl): SourceIdentityRepository

    @Binds
    @Singleton
    abstract fun bindThreadNovelModeRepository(impl: CollectionRepositoryImpl): ThreadNovelModeRepository

    @Binds
    @Singleton
    abstract fun bindAiCacheRepository(impl: RoomAiCacheRepository): AiCacheRepository

    companion object {
        @Provides
        @Singleton
        fun provideCollectionDatabase(@ApplicationContext context: Context): CollectionDatabase =
            Room.databaseBuilder(context, CollectionDatabase::class.java, "collection.db")
                .addMigrations(*CollectionDatabase.ALL_MIGRATIONS)
                .build()

        @Provides
        fun provideCollectionDao(db: CollectionDatabase): CollectionDao = db.collectionDao()

        @Provides
        fun provideReadingHistoryDao(db: CollectionDatabase): ReadingHistoryDao = db.readingHistoryDao()

        @Provides
        fun provideSavedPostDao(db: CollectionDatabase): SavedPostDao = db.savedPostDao()

        @Provides
        fun providePostReadDao(db: CollectionDatabase): PostReadDao = db.postReadDao()

        @Provides
        fun provideAiDao(db: CollectionDatabase): AiDao = db.aiDao()

        @Provides
        fun provideSourceIdentityDao(db: CollectionDatabase): SourceIdentityDao = db.sourceIdentityDao()
    }
}
