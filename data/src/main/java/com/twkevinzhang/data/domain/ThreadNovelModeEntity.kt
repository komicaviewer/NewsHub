package com.twkevinzhang.data.domain

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

/** Presence of a row means the user turned on the novel reader for that one thread. */
@Entity(
    tableName = "thread_novel_modes",
    primaryKeys = ["sourceKey", "threadId"],
    foreignKeys = [ForeignKey(
        entity = SourceIdentityEntity::class,
        parentColumns = ["sourceKey"],
        childColumns = ["sourceKey"],
        onDelete = ForeignKey.RESTRICT,
        onUpdate = ForeignKey.CASCADE,
    )],
    indices = [Index("sourceKey")],
)
data class ThreadNovelModeEntity(
    val sourceKey: String,
    val threadId: String,
    val enabledAt: Long,
)
