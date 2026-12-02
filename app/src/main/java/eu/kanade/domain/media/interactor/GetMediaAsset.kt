package eu.kanade.domain.media.interactor

import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.source.media.MediaAsset
import eu.kanade.tachiyomi.source.media.MediaItem
import eu.kanade.tachiyomi.source.media.MediaItemType
import kotlinx.coroutines.flow.first
import tachiyomi.domain.media.model.MediaEntry
import tachiyomi.domain.media.repository.MediaEntryRepository

/**
 * Resolves a persisted library entry to the actual image or video resource.
 *
 * Local entries use their persisted content URI and do not require an installed extension.
 * Remote entries are delegated to the extension that owns their source ID so legacy extensions
 * can continue resolving streams, image URLs, and request headers through their existing APIs.
 */
@Inject
class GetMediaAsset(
    private val extensionManager: ExtensionManager,
    private val mediaEntryRepository: MediaEntryRepository,
) {

    suspend fun await(entryId: Long): MediaAsset {
        val entry = mediaEntryRepository.getById(entryId)
            ?: error("Media entry $entryId was not found")
        return await(entry)
    }

    suspend fun await(entry: MediaEntry): MediaAsset {
        entry.localUri?.let { uri ->
            return MediaAsset(
                url = uri,
                mimeType = entry.mimeType,
            )
        }

        val source = extensionManager.loadedMediaSourcesFlow.first()
            .firstOrNull { it.id == entry.sourceId }
            ?: error("Media source ${entry.sourceId} is not currently loaded")

        val item = MediaItem(
            id = entry.remoteId,
            url = entry.url,
            type = MediaItemType.valueOf(entry.type),
            title = entry.title,
            thumbnailUrl = entry.thumbnailUrl,
            description = entry.description,
        )
        val asset = source.getMedia(item)

        return if (asset.mimeType != null || entry.mimeType == null) {
            asset
        } else {
            asset.copy(mimeType = entry.mimeType)
        }
    }
}
