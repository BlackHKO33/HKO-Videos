package eu.kanade.tachiyomi.source.media

import eu.kanade.tachiyomi.source.video.VideoItem
import eu.kanade.tachiyomi.source.video.VideoSource

class LegacyVideoMediaSource(
    private val source: VideoSource,
) : MediaSource {

    override val id: String get() = source.id
    override val name: String get() = source.name
    override val lang: String get() = source.lang
    override val baseUrl: String get() = source.baseUrl

    override suspend fun getPopularEntries(page: Int): MediaPage {
        return source.getVideos(page).toMediaPage()
    }

    override suspend fun getLatestEntries(page: Int): MediaPage {
        return source.getVideos(page).toMediaPage()
    }

    override suspend fun getSearchEntries(page: Int, query: String): MediaPage {
        return source.getVideos(page, query).toMediaPage()
    }

    override suspend fun getContent(item: MediaItem, page: Int): MediaPage {
        return MediaPage(emptyList(), hasNextPage = false)
    }

    override suspend fun getMedia(item: MediaItem): MediaAsset {
        val video = VideoItem(
            id = item.id,
            title = item.title.orEmpty(),
            url = item.url,
            thumbnailUrl = item.thumbnailUrl,
            description = item.description,
        )
        val stream = source.getVideoStream(video)
        return MediaAsset(stream.url, stream.mimeType, stream.headers)
    }

    private fun eu.kanade.tachiyomi.source.video.VideoPage.toMediaPage(): MediaPage {
        return MediaPage(
            items = videos.map { video ->
                MediaItem(
                    id = video.id,
                    url = video.url,
                    type = MediaItemType.VIDEO,
                    title = video.title,
                    thumbnailUrl = video.thumbnailUrl,
                    description = video.description,
                )
            },
            hasNextPage = hasNextPage,
        )
    }
}
