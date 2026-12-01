package eu.kanade.tachiyomi.source.media

import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga

class LegacyMangaMediaSource(
    private val source: Source,
) : MediaSource {

    override val id: String get() = source.id.toString()
    override val name: String get() = source.name
    override val lang: String get() = source.lang
    override val baseUrl: String get() = (source as? eu.kanade.tachiyomi.source.online.HttpSource)?.baseUrl.orEmpty()

    override suspend fun getPopularEntries(page: Int): MediaPage {
        return source.getPopularManga(page).toMediaPage()
    }

    override suspend fun getLatestEntries(page: Int): MediaPage {
        return source.getLatestUpdates(page).toMediaPage()
    }

    override suspend fun getSearchEntries(page: Int, query: String): MediaPage {
        return source.getSearchManga(page, query, FilterList()).toMediaPage()
    }

    override suspend fun getContent(item: MediaItem, page: Int): MediaPage {
        val manga = item.toSManga()
        val update = source.getMangaUpdate(
            manga = manga,
            chapters = emptyList(),
            fetchDetails = false,
            fetchChapters = true,
        )
        val chapters = update.chapters
        return MediaPage(
            items = chapters.map { chapter ->
                MediaItem(
                    id = chapter.url,
                    url = chapter.url,
                    type = MediaItemType.COLLECTION,
                    title = chapter.name,
                    description = chapter.scanlator,
                )
            },
            hasNextPage = false,
        )
    }

    override suspend fun getMedia(item: MediaItem): MediaAsset {
        val page = Page(index = 0, url = item.url)
        return MediaAsset(page.imageUrl ?: page.url)
    }

    private fun MediaItem.toSManga(): SManga {
        return SManga.create().also {
            it.url = url
            it.title = title.orEmpty()
            it.thumbnail_url = thumbnailUrl
            it.description = description
            it.initialized = true
        }
    }

    private fun eu.kanade.tachiyomi.source.model.MangasPage.toMediaPage(): MediaPage {
        return MediaPage(
            items = mangas.map { manga ->
                MediaItem(
                    id = manga.url,
                    url = manga.url,
                    type = MediaItemType.COLLECTION,
                    title = manga.title,
                    thumbnailUrl = manga.thumbnail_url,
                    description = manga.description,
                )
            },
            hasNextPage = hasNextPage,
        )
    }
}
