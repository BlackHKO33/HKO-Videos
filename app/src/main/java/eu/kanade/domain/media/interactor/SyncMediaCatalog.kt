package eu.kanade.domain.media.interactor

import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.source.media.MediaItem
import eu.kanade.tachiyomi.source.media.MediaItemType
import kotlinx.coroutines.flow.first
import tachiyomi.domain.media.model.MediaEntry
import tachiyomi.domain.media.repository.MediaEntryRepository

/**
 * Loads catalogue pages from installed extensions and stores their entries in the unified library.
 *
 * This interactor deliberately does not own UI state or remove entries that are absent from a
 * refreshed page. It only inserts or refreshes the page returned by the selected source.
 */
@Inject
class SyncMediaCatalog(
    private val extensionManager: ExtensionManager,
    private val mediaEntryRepository: MediaEntryRepository,
) {

    suspend fun getPopular(sourceId: String, page: Int = 1): List<MediaEntry> {
        val source = getSource(sourceId)
        return persistPage(sourceId, null, source.getPopularEntries(page).items)
    }

    suspend fun getLatest(sourceId: String, page: Int = 1): List<MediaEntry> {
        val source = getSource(sourceId)
        return persistPage(sourceId, null, source.getLatestEntries(page).items)
    }

    suspend fun search(sourceId: String, query: String, page: Int = 1): List<MediaEntry> {
        val source = getSource(sourceId)
        return persistPage(sourceId, null, source.getSearchEntries(page, query).items)
    }

    suspend fun getContent(parent: MediaEntry, page: Int = 1): List<MediaEntry> {
        val source = getSource(parent.sourceId)
        val item = MediaItem(
            id = parent.remoteId,
            url = parent.url,
            type = MediaItemType.valueOf(parent.type),
            title = parent.title,
            thumbnailUrl = parent.thumbnailUrl,
            description = parent.description,
        )
        return persistPage(parent.sourceId, parent.id, source.getContent(item, page).items)
    }

    private suspend fun getSource(sourceId: String) =
        extensionManager.loadedMediaSourcesFlow.first()
            .firstOrNull { it.id.toString() == sourceId }
            ?: error("Media source $sourceId is not currently loaded")

    private suspend fun persistPage(
        sourceId: String,
        parentId: Long?,
        items: List<MediaItem>,
    ): List<MediaEntry> {
        return items.mapIndexed { index, item ->
            val id = mediaEntryRepository.upsert(
                MediaEntry(
                    id = 0,
                    sourceId = sourceId,
                    remoteId = item.id,
                    url = item.url,
                    parentId = parentId,
                    type = item.type.name,
                    title = item.title,
                    thumbnailUrl = item.thumbnailUrl,
                    description = item.description,
                    mimeType = null,
                    localUri = null,
                    favoriteAt = null,
                    order = index.toLong(),
                ),
            )
            checkNotNull(mediaEntryRepository.getById(id)) {
                "Media entry $id was not found after saving"
            }
        }
    }
}
