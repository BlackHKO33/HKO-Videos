package eu.kanade.tachiyomi.source.media

import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource

class LegacyMangaMediaSource(
    private val source: Source,
) : MediaSource {

    override val id: String get() = source.id.toString()
    override val name: String get() = source.name
    override val lang: String get() = source.lang
    override val baseUrl: String get() = (source as? HttpSource)?.baseUrl.orEmpty()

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
        if (item.id.startsWith("chapter:")) {
            val chapter = SChapter.create().also {
                it.url = item.url
                it.name = item.title.orEmpty()
            }
            val pages = source.getPageList(chapter)
            return MediaPage(
                items = pages.mapIndexed { index, page ->
                    val imageUrl = page.imageUrl ?: page.url
                    MediaItem(
                        id = "page:$index:${page.url}",
                        url = imageUrl,
                        type = MediaItemType.IMAGE,
                        title = "Page ${index + 1}",
                    )
                },
                hasNextPage = false,
            )
        }

        val update = source.getMangaUpdate(
            manga = item.toSManga(),
            chapters = emptyList(),
            fetchDetails = false,
            fetchChapters = true,
        )
        return MediaPage(
            items = update.chapters.map { chapter ->
                MediaItem(
                    id = "chapter:${chapter.url}",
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
        val httpSource = source as? HttpSource ?: return MediaAsset(item.url)
        val page = Page(index = 0, url = item.url)
        val imageUrl = page.imageUrl ?: httpSource.getImageUrl(page)
        return MediaAsset(imageUrl)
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
