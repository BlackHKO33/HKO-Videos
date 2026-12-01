package eu.kanade.domain.media.interactor

import dev.zacsweers.metro.Inject
import tachiyomi.domain.media.model.MediaEntry
import tachiyomi.domain.media.repository.MediaEntryRepository

/**
 * Stores a user-selected local video in the unified media library.
 *
 * The URI is kept as both the stable local identifier and the playback location. The UI remains
 * responsible for taking and releasing Android persistable URI permissions.
 */
@Inject
class ImportLocalVideo(
    private val mediaEntryRepository: MediaEntryRepository,
) {

    suspend fun await(
        uri: String,
        displayName: String? = null,
        mimeType: String? = "video/*",
    ): Long {
        require(uri.isNotBlank()) { "A local video URI is required" }

        return mediaEntryRepository.upsert(
            MediaEntry(
                id = 0,
                sourceId = LOCAL_MEDIA_SOURCE_ID,
                remoteId = uri,
                url = uri,
                parentId = null,
                type = "VIDEO",
                title = displayName,
                thumbnailUrl = null,
                description = null,
                mimeType = mimeType,
                localUri = uri,
                favoriteAt = null,
                order = 0,
            ),
        )
    }

    suspend fun remove(entryId: Long) {
        mediaEntryRepository.delete(entryId)
    }

    companion object {
        const val LOCAL_MEDIA_SOURCE_ID = "local"
    }
}
