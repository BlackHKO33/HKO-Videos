package eu.kanade.tachiyomi.ui.media

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import eu.kanade.domain.media.interactor.GetMediaAsset
import eu.kanade.domain.media.interactor.SyncMediaCatalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tachiyomi.domain.media.model.MediaEntry
import tachiyomi.domain.media.repository.MediaEntryRepository
import tachiyomi.domain.storage.service.StorageManager
import java.net.HttpURLConnection
import java.net.URL

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class MediaEntryViewModel(
    private val repository: MediaEntryRepository,
    private val syncMediaCatalog: SyncMediaCatalog,
    private val getMediaAsset: GetMediaAsset,
    private val storageManager: StorageManager,
) : ViewModel() {

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    fun loadCollection(sourceId: String, url: String, title: String?) {
        viewModelScope.launch {
            _state.value = State(isLoading = true)
            runCatching {
                val existing = repository.getBySourceAndRemoteId(
                    sourceId = sourceId,
                    remoteId = url,
                    parentId = null,
                )
                val entryId = existing?.id ?: repository.upsert(
                    MediaEntry(
                        id = 0,
                        sourceId = sourceId,
                        remoteId = url,
                        url = url,
                        parentId = null,
                        type = "COLLECTION",
                        title = title,
                        thumbnailUrl = null,
                        description = null,
                        mimeType = null,
                        localUri = null,
                        favoriteAt = null,
                        order = 0,
                    ),
                )
                entryId
            }.onSuccess { load(it) }.onFailure { error ->
                _state.value = State(error = error.message ?: "No se pudo abrir el álbum")
            }
        }
    }

    fun load(entryId: Long) {
        viewModelScope.launch {
            _state.value = State(isLoading = true, entryId = entryId)
            runCatching {
                val entry = repository.getById(entryId)
                    ?: error("No se encontró este elemento")
                val contentResult = if (entry.type == "COLLECTION") {
                    syncMediaCatalog.getContent(entry, page = 1)
                } else {
                    null
                }
                val children = repository.getChildren(entry.id)
                val isDownloaded = if (entry.type == "COLLECTION") {
                    withContext(Dispatchers.IO) { isCollectionDownloaded(entry, children) }
                } else {
                    false
                }
                Pair(Triple(entry, children, contentResult), isDownloaded)
            }.onSuccess { (data, isDownloaded) ->
                val (entry, children, contentResult) = data
                _state.value = State(
                    entry = entry,
                    entryId = entryId,
                    children = children,
                    page = 1,
                    hasNextPage = contentResult?.hasNextPage ?: false,
                    diagnostic = contentResult?.diagnostic,
                    isDownloaded = isDownloaded,
                )
            }.onFailure { error ->
                _state.value = State(
                    entryId = entryId,
                    error = error.message ?: "No se pudo cargar el contenido",
                )
            }
        }
    }

    fun downloadCollection() {
        val current = _state.value
        val collection = current.entry ?: return
        if (collection.type != "COLLECTION" || current.isDownloading) return
        val files = current.children.filter { it.type == "IMAGE" || it.type == "VIDEO" }
        if (files.isEmpty()) {
            _state.update { it.copy(downloadError = "No hay archivos para descargar") }
            return
        }

        viewModelScope.launch {
            _state.update {
                it.copy(
                    isDownloading = true,
                    downloadCompleted = 0,
                    downloadTotal = files.size,
                    downloadError = null,
                    downloadMessage = null,
                )
            }
            try {
                withContext(Dispatchers.IO) {
                    val downloadsRoot = storageManager.getDownloadsDirectory()
                        ?: error("No se pudo acceder a la carpeta de descargas configurada en HKO-Videos")
                    val sourceDir = downloadsRoot.findFile("EroMe Videos")
                        ?: downloadsRoot.createDirectory("EroMe Videos")
                        ?: error("No se pudo crear la carpeta EroMe Videos")
                    val albumName = safeFileName(collection.title?.takeIf(String::isNotBlank) ?: "Album")
                    val albumDir = sourceDir.findFile(albumName)
                        ?: sourceDir.createDirectory(albumName)
                        ?: error("No se pudo crear la carpeta del álbum")
                    val imageDir = albumDir.findFile("Imágenes") ?: albumDir.createDirectory("Imágenes")
                        ?: error("No se pudo crear la carpeta Imágenes")
                    val videoDir = albumDir.findFile("Videos") ?: albumDir.createDirectory("Videos")
                        ?: error("No se pudo crear la carpeta Videos")

                    var completed = 0
                    var skipped = 0
                    var failed = 0
                    var videoNumber = 0
                    val failureMessages = mutableListOf<String>()
                    files.forEachIndexed { index, child ->
                        if (child.type == "VIDEO") videoNumber++
                        try {
                            val asset = getMediaAsset.await(child)
                            val folder = if (child.type == "IMAGE") imageDir else videoDir
                            val extension = extensionFor(child.type, asset.url, asset.mimeType)
                            val rawTitle = child.title?.takeIf(String::isNotBlank)
                                ?: URL(asset.url).path.substringAfterLast('/').substringBeforeLast('.')
                                    .takeIf(String::isNotBlank)
                                ?: "${child.type.lowercase()}-${index + 1}"
                            // EroMe gives every video in an album the same title. Add a sequence
                            // number so each video gets its own file instead of being skipped.
                            val rawName = if (child.type == "VIDEO") "$rawTitle-$videoNumber" else rawTitle
                            val fileName = "${safeFileName(rawName)}.$extension"
                            val existing = folder.findFile(fileName)
                            if (existing?.exists() == true) {
                                skipped++
                            } else {
                                val output = folder.createFile(fileName)
                                    ?: error("No se pudo crear el archivo $fileName")
                                try {
                                    val connection = URL(asset.url).openConnection() as HttpURLConnection
                                    try {
                                        connection.connectTimeout = 30_000
                                        connection.readTimeout = 120_000
                                        connection.instanceFollowRedirects = true
                                        asset.headers.forEach { (name, value) ->
                                            connection.setRequestProperty(name, value)
                                        }
                                        connection.connect()
                                        check(connection.responseCode in 200..299) {
                                            "HTTP ${connection.responseCode} al descargar $fileName"
                                        }
                                        connection.inputStream.use { input ->
                                            output.openOutputStream().use { stream -> input.copyTo(stream) }
                                        }
                                    } finally {
                                        connection.disconnect()
                                    }
                                    completed++
                                } catch (error: Throwable) {
                                    output.delete()
                                    throw error
                                }
                            }
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Throwable) {
                            failed++
                            failureMessages += "${child.title ?: child.type}: ${error.message ?: "error desconocido"}"
                        }
                        _state.update {
                            it.copy(
                                downloadCompleted = index + 1,
                                downloadMessage = "Descargados: $completed · Ya existían: $skipped " +
                                    "· Fallidos: $failed",
                            )
                        }
                    }
                    _state.update {
                        it.copy(
                            isDownloading = false,
                            isDownloaded = failed == 0 && completed + skipped == files.size,
                            downloadMessage = "Proceso terminado: $completed descargados · " +
                                "$skipped existentes · $failed fallidos",
                            downloadError = failureMessages.take(3).takeIf { it.isNotEmpty() }
                                ?.joinToString("\\n"),
                        )
                    }
                }
            } catch (error: Throwable) {
                _state.update {
                    it.copy(
                        isDownloading = false,
                        downloadError = error.message ?: "No se pudo completar la descarga",
                    )
                }
            }
        }
    }

    private suspend fun isCollectionDownloaded(collection: MediaEntry, children: List<MediaEntry>): Boolean {
        val files = children.filter { it.type == "IMAGE" || it.type == "VIDEO" }
        if (files.isEmpty()) return false
        val downloadsRoot = storageManager.getDownloadsDirectory() ?: return false
        val sourceDir = downloadsRoot.findFile("EroMe Videos") ?: return false
        val albumName = safeFileName(collection.title?.takeIf(String::isNotBlank) ?: "Album")
        val albumDir = sourceDir.findFile(albumName) ?: return false
        val imageDir = albumDir.findFile("Imágenes")
        val videoDir = albumDir.findFile("Videos")
        val savedFiles = imageDir?.listFiles().orEmpty().count { it.isFile } +
            videoDir?.listFiles().orEmpty().count { it.isFile }
        return savedFiles >= files.size
    }
    private fun safeFileName(value: String): String =
        value.replace(Regex("""[\\/:*?"<>|]"""), "_").trim().take(100).ifBlank { "archivo" }

    private fun extensionFor(type: String, url: String, mimeType: String?): String {
        val fromUrl = url.substringBefore('?').substringBefore('#').substringAfterLast('.', "")
        if (fromUrl.matches(Regex("[A-Za-z0-9]{2,5}"))) return fromUrl.lowercase()
        return when (mimeType?.lowercase()) {
            "image/jpeg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            "video/webm" -> "webm"
            "video/mp4" -> "mp4"
            else -> if (type == "VIDEO") "mp4" else "jpg"
        }
    }

    fun loadNextPage() {
        val current = _state.value
        val entry = current.entry ?: return
        if (!current.hasNextPage || current.isLoadingMore || current.isLoading) return

        viewModelScope.launch {
            _state.update { it.copy(isLoadingMore = true, paginationError = null) }
            runCatching {
                val result = syncMediaCatalog.getContent(entry, page = current.page + 1)
                repository.getChildren(entry.id) to result.hasNextPage
            }.onSuccess { (children, hasNextPage) ->
                _state.update {
                    it.copy(
                        children = children,
                        page = current.page + 1,
                        hasNextPage = hasNextPage,
                        isLoadingMore = false,
                    )
                }
            }.onFailure { error ->
                _state.update {
                    it.copy(
                        isLoadingMore = false,
                        paginationError = error.message ?: "No se pudo cargar la siguiente página",
                    )
                }
            }
        }
    }

    @Immutable
    data class State(
        val entry: MediaEntry? = null,
        val entryId: Long? = null,
        val children: List<MediaEntry> = emptyList(),
        val page: Int = 0,
        val hasNextPage: Boolean = false,
        val isLoading: Boolean = false,
        val isLoadingMore: Boolean = false,
        val error: String? = null,
        val paginationError: String? = null,
        val diagnostic: String? = null,
        val isDownloading: Boolean = false,
        val downloadCompleted: Int = 0,
        val downloadTotal: Int = 0,
        val downloadMessage: String? = null,
        val downloadError: String? = null,
        val isDownloaded: Boolean = false,
    )
}
