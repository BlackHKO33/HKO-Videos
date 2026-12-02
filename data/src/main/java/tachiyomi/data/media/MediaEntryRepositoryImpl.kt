package tachiyomi.data.media

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import tachiyomi.data.Database
import tachiyomi.data.subscribeToList
import tachiyomi.domain.media.model.MediaEntry
import tachiyomi.domain.media.repository.MediaEntryRepository

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class MediaEntryRepositoryImpl(
    private val database: Database,
) : MediaEntryRepository {

    override suspend fun getById(id: Long): MediaEntry? {
        return database.media_entryQueries.getById(id, ::mapMediaEntry).awaitAsOneOrNull()
    }

    override suspend fun getBySourceAndRemoteId(
        sourceId: String,
        remoteId: String,
        parentId: Long?,
    ): MediaEntry? {
        return database.media_entryQueries.getBySourceAndRemoteId(
            sourceId = sourceId,
            remoteId = remoteId,
            parentId = parentId,
            mapper = ::mapMediaEntry,
        ).awaitAsOneOrNull()
    }

    override suspend fun getTopLevel(): List<MediaEntry> {
        return database.media_entryQueries.getTopLevel(::mapMediaEntry).awaitAsList()
    }

    override fun getTopLevelAsFlow(): Flow<List<MediaEntry>> {
        return database.media_entryQueries.getTopLevel(::mapMediaEntry).subscribeToList()
    }

    override suspend fun getChildren(parentId: Long): List<MediaEntry> {
        return database.media_entryQueries.getChildren(parentId, ::mapMediaEntry).awaitAsList()
    }

    override fun getChildrenAsFlow(parentId: Long): Flow<List<MediaEntry>> {
        return database.media_entryQueries.getChildren(parentId, ::mapMediaEntry).subscribeToList()
    }

    override suspend fun getFavorites(): List<MediaEntry> {
        return database.media_entryQueries.getFavorites(::mapMediaEntry).awaitAsList()
    }

    override suspend fun upsert(entry: MediaEntry): Long {
        return database.media_entryQueries.upsert(
            sourceId = entry.sourceId,
            remoteId = entry.remoteId,
            remoteUrl = entry.url,
            parentId = entry.parentId,
            itemType = entry.type,
            remoteTitle = entry.title,
            remoteThumbnail = entry.thumbnailUrl,
            remoteDescription = entry.description,
            remoteMimeType = entry.mimeType,
            localUri = entry.localUri,
            userFavoriteAt = entry.favoriteAt,
            remoteOrder = entry.order,
        ).awaitAsOne()
    }

    override suspend fun updateFavorite(id: Long, favoriteAt: Long?) {
        database.media_entryQueries.updateFavorite(favoriteAt = favoriteAt, id = id)
    }

    override suspend fun delete(id: Long) {
        database.media_entryQueries.deleteById(id)
    }

    private fun mapMediaEntry(
        id: Long,
        sourceId: String,
        remoteId: String,
        remoteUrl: String,
        parentId: Long?,
        itemType: String,
        remoteTitle: String?,
        remoteThumbnail: String?,
        remoteDescription: String?,
        remoteMimeType: String?,
        localUri: String?,
        userFavoriteAt: Long?,
        remoteOrder: Long,
    ) = MediaEntry(
        id = id,
        sourceId = sourceId,
        remoteId = remoteId,
        url = remoteUrl,
        parentId = parentId,
        type = itemType,
        title = remoteTitle,
        thumbnailUrl = remoteThumbnail,
        description = remoteDescription,
        mimeType = remoteMimeType,
        localUri = localUri,
        favoriteAt = userFavoriteAt,
        order = remoteOrder,
    )
}
