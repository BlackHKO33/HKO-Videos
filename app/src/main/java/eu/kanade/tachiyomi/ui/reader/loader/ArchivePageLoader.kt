package eu.kanade.tachiyomi.ui.reader.loader

import android.content.Context
import android.net.Uri
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.util.lang.compareToCaseInsensitiveNaturalOrder
import mihon.core.archive.ArchiveReader
import tachiyomi.core.common.util.system.ImageUtil
import java.io.File

/**
 * Loader used to load a chapter from an archive file.
 */
internal class ArchivePageLoader(
    private val reader: ArchiveReader,
    private val context: Context,
) : PageLoader() {
    private val temporaryVideoFiles = mutableListOf<File>()
    override var isLocal: Boolean = true

    override suspend fun getPages(): List<ReaderPage> = reader.useEntries { entries ->
        entries
            .filter {
                it.isFile && (
                    ReaderPage.isVideoFile(it.name) ||
                        ImageUtil.isImage(it.name) { reader.getInputStream(it.name)!! }
                    )
            }
            .sortedWith { f1, f2 -> f1.name.compareToCaseInsensitiveNaturalOrder(f2.name) }
            .mapIndexed { i, entry ->
                ReaderPage(i).apply {
                    if (ReaderPage.isVideoFile(entry.name)) {
                        val extension = entry.name.substringAfterLast('.', "mp4")
                        val tempFile = File.createTempFile("reader-video-", ".$extension", context.cacheDir)
                        reader.getInputStream(entry.name)!!.use { input ->
                            tempFile.outputStream().use { output -> input.copyTo(output) }
                        }
                        temporaryVideoFiles += tempFile
                        mediaType = ReaderPage.MediaType.VIDEO
                        mediaUrl = Uri.fromFile(tempFile).toString()
                    } else {
                        stream = { reader.getInputStream(entry.name)!! }
                    }
                    status = Page.State.Ready
                }
            }
            .toList()
    }

    override suspend fun loadPage(page: ReaderPage) {
        check(!isRecycled)
    }

    override fun recycle() {
        super.recycle()
        reader.close()
        temporaryVideoFiles.forEach(File::delete)
        temporaryVideoFiles.clear()
    }
}
