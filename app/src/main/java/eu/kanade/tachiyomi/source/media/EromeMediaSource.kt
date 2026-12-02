package eu.kanade.tachiyomi.source.media

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

/**
 * Adds video extraction to the existing EroMe manga extension without changing its APK.
 *
 * Keeping this adapter in HKO-Videos is intentional: HKO-Mihon can continue loading the
 * shared EroMe extension because the APK does not gain a dependency on HKO-Videos-only APIs.
 */
class EromeMediaSource(
    private val catalogueSource: MediaSource,
    private val client: OkHttpClient,
) : MediaSource {

    override val id: String get() = catalogueSource.id
    override val name: String get() = catalogueSource.name
    override val lang: String get() = catalogueSource.lang
    override val baseUrl: String get() = catalogueSource.baseUrl.ifBlank { BASE_URL }

    override suspend fun getPopularEntries(page: Int): MediaPage =
        catalogueSource.getPopularEntries(page)

    override suspend fun getLatestEntries(page: Int): MediaPage =
        catalogueSource.getLatestEntries(page)

    override suspend fun getSearchEntries(page: Int, query: String): MediaPage =
        catalogueSource.getSearchEntries(page, query)

    override suspend fun getContent(item: MediaItem, page: Int): MediaPage {
        if (item.type != MediaItemType.COLLECTION || page > 1) {
            return MediaPage(emptyList(), hasNextPage = false)
        }

        val request = Request.Builder()
            .url(item.url)
            .header("Referer", BASE_URL)
            .get()
            .build()

        val document = withContext(Dispatchers.IO) {
            client.newCall(request).execute().use { response ->
                check(response.isSuccessful) {
                    "EroMe respondió con HTTP ${response.code}"
                }
                val body = response.body ?: error("EroMe devolvió una respuesta vacía")
                Jsoup.parse(body.string(), item.url)
            }
        }

        val albumTitle = document.selectFirst(".album-title, .page-content h1, h1")
            ?.text()?.trim().orEmpty().ifBlank { item.title.orEmpty() }

        val mediaItems = document.select("div.img img, video").mapIndexedNotNull { index, element ->
            if (element.normalName() == "video") {
                createVideoItem(element, item.url, albumTitle, index)
            } else {
                val imageUrl = firstNonBlank(
                    element.absUrl("data-src"),
                    element.absUrl("src"),
                    element.absUrl("data-original"),
                    element.attr("data-src"),
                    element.attr("src"),
                ) ?: return@mapIndexedNotNull null

                MediaItem(
                    id = "${item.url}#image-$index",
                    url = imageUrl,
                    type = MediaItemType.IMAGE,
                    title = "Imagen ${index + 1}",
                    thumbnailUrl = imageUrl,
                    description = albumTitle,
                )
            }
        }.distinctBy { it.id }

        return MediaPage(mediaItems, hasNextPage = false)
    }

    override suspend fun getMedia(item: MediaItem): MediaAsset {
        val mimeType = when (item.type) {
            MediaItemType.VIDEO -> mimeTypeFor(item.url)
            MediaItemType.IMAGE -> mimeTypeFor(item.url)
            MediaItemType.COLLECTION -> null
        }
        return MediaAsset(
            url = item.url,
            mimeType = mimeType,
            headers = mapOf(
                "Referer" to item.description?.takeIf { it.startsWith(BASE_URL) } ?: BASE_URL,
            ),
        )
    }

    private fun createVideoItem(
        video: Element,
        albumUrl: String,
        albumTitle: String,
        index: Int,
    ): MediaItem? {
        val source = sequenceOf(
            video.attr("src"),
            video.attr("data-src"),
            video.attr("data-video"),
            video.attr("data-url"),
            video.attr("data-hls"),
            video.attr("data-mp4"),
        ).plus(
            video.select("source").asSequence().flatMap { child ->
                sequenceOf(
                    child.attr("src"),
                    child.attr("data-src"),
                    child.attr("data-hls"),
                    child.attr("data-mp4"),
                )
            },
        ).mapNotNull { raw -> resolveUrl(raw, albumUrl) }
            .firstOrNull() ?: return null

        val poster = firstNonBlank(
            video.absUrl("poster"),
            video.attr("poster"),
            video.absUrl("data-poster"),
            video.attr("data-poster"),
        )

        return MediaItem(
            id = "$albumUrl#video-$index",
            url = source,
            type = MediaItemType.VIDEO,
            title = if (albumTitle.isBlank()) "Vídeo ${index + 1}" else "$albumTitle · Vídeo ${index + 1}",
            thumbnailUrl = poster,
            description = albumUrl,
        )
    }

    private fun resolveUrl(value: String, pageUrl: String): String? {
        val cleaned = value.trim()
        if (cleaned.isBlank()) return null
        return runCatching { pageUrl.toHttpUrl().resolve(cleaned)?.toString() }.getOrNull()
            ?: cleaned.takeIf { it.startsWith("https://") || it.startsWith("http://") }
    }

    private fun firstNonBlank(vararg values: String): String? =
        values.firstOrNull(String::isNotBlank)

    private fun mimeTypeFor(url: String): String? {
        val path = runCatching { url.substringBefore('?').substringBefore('#') }.getOrDefault(url)
        return when (path.substringAfterLast('.', "").lowercase()) {
            "mp4", "m4v" -> "video/mp4"
            "m3u8" -> "application/x-mpegURL"
            "webm" -> "video/webm"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            else -> null
        }
    }

    private companion object {
        const val BASE_URL = "https://www.erome.com"
    }
}
