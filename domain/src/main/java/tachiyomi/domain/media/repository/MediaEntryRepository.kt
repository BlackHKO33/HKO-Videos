package tachiyomi.domain.media.repository

import kotlinx.coroutines.flow.Flow
import tachiyomi.domain.media.model.MediaEntry

interface MediaEntryRepository {
    suspend fun getById(id: Long): MediaEntry?
    suspend fun getBySourceAndRemoteId(
        sourceId: String,
        remoteId: String,
        parentId: Long?,
    ): MediaEntry?
    suspend fun getTopLevel(): List<MediaEntry>
    fun getTopLevelAsFlow(): Flow<List<MediaEntry>>
    suspend fun getChildren(parentId: Long): List<MediaEntry>
    fun getChildrenAsFlow(parentId: Long): Flow<List<MediaEntry>>
    suspend fun getFavorites(): List<MediaEntry>
    suspend fun upsert(entry: MediaEntry): Long
    suspend fun updateFavorite(id: Long, favoriteAt: Long?)
    suspend fun delete(id: Long)
}
