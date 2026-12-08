package com.twkevinzhang.data.domain

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ThreadNovelModeDao {
    @Query(
        "SELECT EXISTS(SELECT 1 FROM thread_novel_modes " +
            "WHERE sourceKey = :sourceKey AND threadId = :threadId)",
    )
    fun observeEnabled(sourceKey: String, threadId: String): Flow<Boolean>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ThreadNovelModeEntity)

    @Query("DELETE FROM thread_novel_modes WHERE sourceKey = :sourceKey AND threadId = :threadId")
    suspend fun delete(sourceKey: String, threadId: String)
}
