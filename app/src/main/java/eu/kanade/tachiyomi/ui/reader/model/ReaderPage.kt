package eu.kanade.tachiyomi.ui.reader.model

import eu.kanade.tachiyomi.source.model.Page
import java.io.InputStream

open class ReaderPage(
    index: Int,
    url: String = "",
    imageUrl: String? = null,
    var stream: (() -> InputStream)? = null,
) : Page(index, url, imageUrl, null) {

    open lateinit var chapter: ReaderChapter

    /** Set by a viewer before the download; filled during [Page.State.DownloadImage]. */
    @Volatile
    var downloadStream: DownloadStream? = null

    /** Media kind detected from the server response. */
    var mediaType: MediaType = MediaType.UNKNOWN
    var mediaUrl: String? = null
    var mediaHeaders: Map<String, String> = emptyMap()

    enum class MediaType { IMAGE, VIDEO, UNKNOWN }

    companion object {
        private val videoExtensions = setOf("mp4", "m4v", "webm", "mkv", "mov", "avi", "3gp", "ts", "mpeg", "mpg")

        fun isVideoFile(name: String?): Boolean =
            name?.substringAfterLast('.', "")?.lowercase() in videoExtensions
    }
}
