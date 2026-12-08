package com.twkevinzhang.data

import kotlinx.coroutines.flow.Flow
import com.twkevinzhang.data.domain.SourceIdentityEntity
import com.twkevinzhang.extension_api.SourceIdentity

interface SourceIdentityRepository {
    suspend fun register(identity: SourceIdentity): SourceIdentityEntity
    suspend fun getByKey(sourceKey: String): SourceIdentityEntity?
    fun observeUnresolved(): Flow<List<SourceIdentityEntity>>
}
