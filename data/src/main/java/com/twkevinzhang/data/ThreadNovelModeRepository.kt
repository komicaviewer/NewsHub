package com.twkevinzhang.data

import kotlinx.coroutines.flow.Flow

interface ThreadNovelModeRepository {
    fun observeNovelMode(sourceKey: String, threadId: String): Flow<Boolean>
    suspend fun setNovelMode(sourceKey: String, threadId: String, enabled: Boolean)
}
