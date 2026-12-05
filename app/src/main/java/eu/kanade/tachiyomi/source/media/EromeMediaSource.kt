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

        // EroMe may return a reduced page to generic app clients. Request the same
        // mobile HTML variant used by a regular Android browser.
        val request = Request.Builder()
            .url(item.url)
            .header("User-Agent", MOBILE_USER_AGENT)
            .header(
                "Accept",
                "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8",
            )
            .header("Accept-Language", "en-US,en;q=0.9,es;q=0.8")
            .header("Upgrade-Insecure-Requests", "1")
            .header("Referer", BASE_URL)
            .get()
            .build()

        val (document, responseCode, htmlLength) = withContext(Dispatchers.IO) {
            client.newCall(request).execute().use { response ->
                check(response.isSuccessful) {
                    "EroMe respondió con HTTP ${response.code}"
                }
                val body = response.body ?: error("EroMe devolvió una respuesta vacía")
                val html = body.string()
                Triple(Jsoup.parse(html, item.url), response.code, html.length)
            }
        }

        val albumTitle = document.selectFirst(".album-title, .page-content h1, h1")
            ?.text()?.trim().orEmpty().ifBlank { item.title.orEmpty() }

        val imageItems = document.select("div.img img").mapNotNull { image ->
            val imageUrl = firstNonBlank(
                image.absUrl("data-src"),
                image.absUrl("src"),
                image.absUrl("data-original"),
                image.attr("data-src"),
                image.attr("src"),
            ) ?: return@mapNotNull null

            MediaItem(
                id = "",
                url = imageUrl,
                type = MediaItemType.IMAGE,
                title = null,
                thumbnailUrl = imageUrl,
                description = albumTitle,
            )
        }.distinctBy { it.url }
            .mapIndexed { index, image ->
                image.copy(
                    id = "${item.url}#image-$index",
                    title = "Imagen ${index + 1}",
                )
            }

        // EroMe stores each playable item inside a .media-group. Video albums use
        // a hidden .video-lg container whose <video> element contains one or more
        // <source src="..."> nodes. Select the source nodes directly: relying only
        // on the outer <video> element misses variants and can count Video.js clones.
        val videoItems = document.select(
            ".media-group .video-lg source[src], .media-group video source[src], video source[src]",
        ).mapNotNull { source ->
            val videoUrl = resolveUrl(source.attr("src"), item.url) ?: return@mapNotNull null
            val mediaGroup = source.closest(".media-group")
            val poster = source.closest("video")?.let { video ->
                firstNonBlank(
                    video.absUrl("poster"),
                    video.attr("poster"),
                    video.absUrl("data-poster"),
                    video.attr("data-poster"),
                )
            }
            val mediaId = mediaGroup?.selectFirst(".video-lg video, video")?.id()
                ?.removeSuffix("_html5_api")
                ?.removePrefix("player-lg-")
                ?.removePrefix("player-")
                ?.takeIf(String::isNotBlank)
                ?: videoUrl.substringBefore('?').substringAfterLast('/').substringBeforeLast('.')

            MediaItem(
                id = "${item.url}#video-$mediaId",
                url = videoUrl,
                type = MediaItemType.VIDEO,
                title = if (albumTitle.isBlank()) "Vídeo" else albumTitle,
                thumbnailUrl = poster,
                description = item.url,
            )
        }.distinctBy { it.url }.toList()

        // Some album pages expose the MP4 URL in inline player configuration instead
        // of a populated <source>. Recover EroMe's v*.erome.com MP4 URLs from the
        // returned HTML as a fallback, including JSON-escaped URLs.
        val normalizedHtml = document.html().replace("\\/", "/")
        val configuredVideoUrls = document.select("[data-setup], [data-video], [data-src], [data-url]")
            .flatMap { element ->
                sequenceOf(
                    element.attr("data-setup"),
                    element.attr("data-video"),
                    element.attr("data-src"),
                    element.attr("data-url"),
                ).flatMap { value ->
                    VIDEO_URL_REGEX.findAll(value).map { it.value }
                }.toList()
            }
        val htmlVideoUrls = (
            VIDEO_URL_REGEX.findAll(normalizedHtml).map {
                it.value
            } + configuredVideoUrls.asSequence()
            )
            .mapNotNull { match -> resolveUrl(match, item.url) }
            .distinct()
            .filterNot { url -> videoItems.any { it.url == url } }
            .mapIndexed { index, url ->
                MediaItem(
                    id = "${item.url}#video-html-$index",
                    url = url,
                    type = MediaItemType.VIDEO,
                    title = if (albumTitle.isBlank()) {
                        "Vídeo ${videoItems.size + index + 1}"
                    } else {
                        "$albumTitle · Vídeo ${videoItems.size + index + 1}"
                    },
                    thumbnailUrl = null,
                    description = item.url,
                )
            }
            .toList()

        val mediaItems = (imageItems + videoItems + htmlVideoUrls).distinctBy { it.id }
        val sourceSelectorCount = document.select(
            ".media-group .video-lg source[src], .media-group video source[src], video source[src]",
        ).size
        val mp4UrlCount = VIDEO_URL_REGEX.findAll(normalizedHtml).count()
        val diagnostic = listOf(
            "Diagnóstico temporal de EroMe",
            "HTTP: $responseCode",
            "HTML recibido: $htmlLength caracteres",
            "Bloques .media-group: ${document.select(".media-group").size}",
            "Etiquetas video: ${document.select("video").size}",
            "Etiquetas source[src]: ${document.select("source[src]").size}",
            "Fuentes de vídeo encontradas por selector: $sourceSelectorCount",
            "Enlaces v*.erome.com en HTML: $mp4UrlCount",
            "Imágenes detectadas: ${imageItems.size}",
            "Vídeos detectados: ${videoItems.size + htmlVideoUrls.size}",
        ).joinToString("\n")
        return MediaPage(mediaItems, hasNextPage = false, diagnostic = diagnostic)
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
                "User-Agent" to MOBILE_USER_AGENT,
                "Accept" to "video/mp4,video/webm,video/*;q=0.9,image/*;q=0.8,*/*;q=0.7",
                "Accept-Language" to "en-US,en;q=0.9,es;q=0.8",
                "Referer" to (item.description?.takeIf { it.startsWith(BASE_URL) } ?: BASE_URL),
            ),
        )
    }

    private fun createVideoItem(
        video: Element,
        albumUrl: String,
        albumTitle: String,
        index: Int,
    ): MediaItem? {
        val setupUrls = VIDEO_URL_REGEX.findAll(video.attr("data-setup"))
            .map { it.value }
        val source = (
            sequenceOf(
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
            ) + setupUrls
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
        const val MOBILE_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        val VIDEO_URL_REGEX = Regex(
            """https?://v\d+\.erome\.com/[^\s"'<>]+""",
            RegexOption.IGNORE_CASE,
        )
    }
}
