package eu.kanade.tachiyomi.source.video

/**
 * A source that provides online video listings and playable stream URLs.
 *
 * Video sources are loaded from the same trusted extension APKs as manga sources,
 * but remain separate from the manga catalogue and chapter APIs.
 */
interface VideoSource {

    /** Stable identifier for this provider. */
    val id: String

    /** Display name shown in the video sources screen. */
    val name: String

    /** Provider language, using the same short language codes as manga sources. */
    val lang: String

    /** Website home URL. */
    val baseUrl: String

    /** Search videos or browse the provider's catalogue. */
    suspend fun getVideos(page: Int, query: String = ""): VideoPage

    /** Resolve a catalogue item to a playable stream. */
    suspend fun getVideoStream(video: VideoItem): VideoStream
}

/** Factory for providers that expose more than one video source. */
interface VideoSourceFactory {
    fun createVideoSources(): List<VideoSource>
}

/** A video entry returned by a provider. */
data class VideoItem(
    val id: String,
    val title: String,
    val url: String,
    val thumbnailUrl: String? = null,
    val description: String? = null,
)

/** A paginated set of videos. */
data class VideoPage(
    val videos: List<VideoItem>,
    val hasNextPage: Boolean,
)

/** A playable stream returned by [VideoSource]. */
data class VideoStream(
    val url: String,
    val mimeType: String? = null,
    val headers: Map<String, String> = emptyMap(),
)
