package com.twkevinzhang.data.domain

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

/** Cached translation of one text block; [textHash] changes whenever the original text does. */
@Entity(
    tableName = "ai_translations",
    primaryKeys = ["sourceKey", "textHash", "targetLang"],
    foreignKeys = [ForeignKey(
        entity = SourceIdentityEntity::class,
        parentColumns = ["sourceKey"],
        childColumns = ["sourceKey"],
        onDelete = ForeignKey.RESTRICT,
        onUpdate = ForeignKey.CASCADE,
    )],
    indices = [Index("sourceKey")],
)
data class AiTranslationEntity(
    val sourceKey: String,
    val textHash: String,
    val targetLang: String,
    val translated: String,
    val lastUsedAt: Long,
)

@Entity(
    tableName = "ai_summaries",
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
data class AiSummaryEntity(
    val sourceKey: String,
    val threadId: String,
    val content: String,
    val coveredCount: Int,
    val createdAt: Long,
)

/** The user's translate toggle for one thread; no row means they never touched it. */
@Entity(
    tableName = "ai_thread_translations",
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
data class AiThreadTranslationEntity(
    val sourceKey: String,
    val threadId: String,
    val enabled: Boolean,
)
