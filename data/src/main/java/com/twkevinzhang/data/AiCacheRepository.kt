package com.twkevinzhang.data

import com.twkevinzhang.data.domain.AiDao
import com.twkevinzhang.data.domain.AiSummaryEntity
import com.twkevinzhang.data.domain.AiThreadTranslationEntity
import com.twkevinzhang.data.domain.AiTranslationEntity
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class AiSummary(val content: String, val coveredCount: Int, val createdAt: Long)

interface AiCacheRepository {
    /** Returns textHash to translation for the cached hashes, and marks them as just used. */
    suspend fun translations(sourceKey: String, hashes: List<String>, lang: String): Map<String, String>
    suspend fun saveTranslations(sourceKey: String, lang: String, byHash: Map<String, String>)
    fun observeSummary(sourceKey: String, threadId: String): Flow<AiSummary?>
    suspend fun saveSummary(sourceKey: String, threadId: String, content: String, coveredCount: Int)

    /** Null means the user never set the toggle for this thread. */
    fun observeThreadTranslate(sourceKey: String, threadId: String): Flow<Boolean?>
    suspend fun setThreadTranslate(sourceKey: String, threadId: String, enabled: Boolean)
    suspend fun purgeTranslationsOlderThan(epochMillis: Long)

    /** Clears translations and summaries; per-thread toggles are preferences and stay. */
    suspend fun clearAll()
}

class RoomAiCacheRepository @Inject constructor(
    private val dao: AiDao,
) : AiCacheRepository {

    override suspend fun translations(
        sourceKey: String,
        hashes: List<String>,
        lang: String,
    ): Map<String, String> {
        val now = System.currentTimeMillis()
        return hashes.chunked(MAX_HASHES_PER_QUERY).flatMap { chunk ->
            dao.touchTranslations(sourceKey, chunk, lang, now)
            dao.getTranslations(sourceKey, chunk, lang)
        }.associate { it.textHash to it.translated }
    }

    override suspend fun saveTranslations(sourceKey: String, lang: String, byHash: Map<String, String>) {
        val now = System.currentTimeMillis()
        dao.upsertTranslations(
            byHash.map { (hash, translated) ->
                AiTranslationEntity(sourceKey, hash, lang, translated, lastUsedAt = now)
            },
        )
    }

    override fun observeSummary(sourceKey: String, threadId: String): Flow<AiSummary?> =
        dao.observeSummary(sourceKey, threadId).map { entity ->
            entity?.let { AiSummary(it.content, it.coveredCount, it.createdAt) }
        }

    override suspend fun saveSummary(
        sourceKey: String,
        threadId: String,
        content: String,
        coveredCount: Int,
    ) {
        dao.upsertSummary(
            AiSummaryEntity(sourceKey, threadId, content, coveredCount, System.currentTimeMillis()),
        )
    }

    override fun observeThreadTranslate(sourceKey: String, threadId: String): Flow<Boolean?> =
        dao.observeThreadTranslate(sourceKey, threadId)

    override suspend fun setThreadTranslate(sourceKey: String, threadId: String, enabled: Boolean) {
        dao.upsertThreadTranslation(AiThreadTranslationEntity(sourceKey, threadId, enabled))
    }

    override suspend fun purgeTranslationsOlderThan(epochMillis: Long) {
        dao.deleteTranslationsOlderThan(epochMillis)
    }

    override suspend fun clearAll() {
        dao.deleteAllTranslations()
        dao.deleteAllSummaries()
    }

    private companion object {
        /** SQLite on API 29 binds at most 999 variables; leave room for the other parameters. */
        const val MAX_HASHES_PER_QUERY = 900
    }
}
