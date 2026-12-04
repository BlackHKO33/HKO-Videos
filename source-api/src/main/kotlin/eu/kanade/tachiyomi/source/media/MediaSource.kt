package eu.kanade.tachiyomi.source.media

/**
 * A source that exposes catalogue entries containing images, videos, or nested collections.
 *
 * Existing manga and video source APIs remain supported while extensions migrate to this API.
 */
interface MediaSource {

    val id: String
    val name: String
    val lang: String
    val baseUrl: String

    suspend fun getPopularEntries(page: Int): MediaPage

    suspend fun getLatestEntries(page: Int): MediaPage

    suspend fun getSearchEntries(page: Int, query: String): MediaPage

    suspend fun getContent(item: MediaItem, page: Int): MediaPage

    suspend fun getMedia(item: MediaItem): MediaAsset
}

/** Factory for extensions that expose multiple unified media sources. */
interface MediaSourceFactory {
    fun createMediaSources(): List<MediaSource>
}

/** A catalogue entry or item contained in another entry. */
data class MediaItem(
    val id: String,
    val url: String,
    val type: MediaItemType,
    val title: String? = null,
    val thumbnailUrl: String? = null,
    val description: String? = null,
)

/** The kind of content represented by a [MediaItem]. */
enum class MediaItemType {
    COLLECTION,
    IMAGE,
    VIDEO,
}

/** A paginated set of catalogue entries or child items. */
data class MediaPage(
    val items: List<MediaItem>,
    val hasNextPage: Boolean,
    val diagnostic: String? = null,
) {
    // Keep the original JVM constructor so already-published extensions remain compatible.
    constructor(items: List<MediaItem>, hasNextPage: Boolean) : this(items, hasNextPage, null)
}

/** A playable or displayable resource resolved by a [MediaSource]. */
data class MediaAsset(
    val url: String,
    val mimeType: String? = null,
    val headers: Map<String, String> = emptyMap(),
)
