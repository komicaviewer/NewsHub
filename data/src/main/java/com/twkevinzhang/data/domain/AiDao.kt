package com.twkevinzhang.data.domain

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AiDao {
    @Query(
        "SELECT * FROM ai_translations " +
            "WHERE sourceKey = :sourceKey AND targetLang = :lang AND textHash IN (:hashes)",
    )
    suspend fun getTranslations(sourceKey: String, hashes: List<String>, lang: String): List<AiTranslationEntity>

    @Query(
        "UPDATE ai_translations SET lastUsedAt = :usedAt " +
            "WHERE sourceKey = :sourceKey AND targetLang = :lang AND textHash IN (:hashes)",
    )
    suspend fun touchTranslations(sourceKey: String, hashes: List<String>, lang: String, usedAt: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTranslations(entities: List<AiTranslationEntity>)

    @Query("DELETE FROM ai_translations WHERE lastUsedAt < :epochMillis")
    suspend fun deleteTranslationsOlderThan(epochMillis: Long)

    @Query("DELETE FROM ai_translations")
    suspend fun deleteAllTranslations()

    @Query("SELECT * FROM ai_summaries WHERE sourceKey = :sourceKey AND threadId = :threadId")
    fun observeSummary(sourceKey: String, threadId: String): Flow<AiSummaryEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSummary(entity: AiSummaryEntity)

    @Query("DELETE FROM ai_summaries")
    suspend fun deleteAllSummaries()

    @Query("SELECT enabled FROM ai_thread_translations WHERE sourceKey = :sourceKey AND threadId = :threadId")
    fun observeThreadTranslate(sourceKey: String, threadId: String): Flow<Boolean?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertThreadTranslation(entity: AiThreadTranslationEntity)
}
