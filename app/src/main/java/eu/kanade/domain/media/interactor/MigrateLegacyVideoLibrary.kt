package eu.kanade.domain.media.interactor

import android.content.Context
import android.provider.OpenableColumns
import dev.zacsweers.metro.Inject

/**
 * Copies the local video URIs from the former Videos tab preferences into the unified media
 * repository. The old preference is intentionally retained during the migration period.
 *
 * Import is idempotent because ImportLocalVideo uses the URI as the stable source identifier.
 */
@Inject
class MigrateLegacyVideoLibrary(
    private val context: Context,
    private val importLocalVideo: ImportLocalVideo,
) {

    suspend fun await(): Int {
        val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        val uris = preferences.getStringSet(VIDEO_URIS_KEY, emptySet()).orEmpty().toList()
        var importedCount = 0

        uris.forEach { uriString ->
            val uri = android.net.Uri.parse(uriString)
            val displayName = runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
                    } else {
                        null
                    }
                }
            }.getOrNull()

            val mimeType = runCatching {
                context.contentResolver.getType(uri)
            }.getOrNull() ?: "video/*"

            runCatching {
                importLocalVideo.await(
                    uri = uriString,
                    displayName = displayName ?: uri.lastPathSegment ?: "Video",
                    mimeType = mimeType,
                )
                importedCount++
            }
        }

        return importedCount
    }

    companion object {
        const val PREFERENCES_NAME = "video_library"
        const val VIDEO_URIS_KEY = "video_uris"
    }
}
