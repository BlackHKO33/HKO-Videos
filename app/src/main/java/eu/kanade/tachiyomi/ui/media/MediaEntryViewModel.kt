package eu.kanade.tachiyomi.ui.media

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import eu.kanade.domain.media.interactor.SyncMediaCatalog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tachiyomi.domain.media.model.MediaEntry
import tachiyomi.domain.media.repository.MediaEntryRepository

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class MediaEntryViewModel(
    private val repository: MediaEntryRepository,
    private val syncMediaCatalog: SyncMediaCatalog,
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
                Triple(entry, repository.getChildren(entry.id), contentResult)
            }.onSuccess { (entry, children, contentResult) ->
                _state.value = State(
                    entry = entry,
                    entryId = entryId,
                    children = children,
                    page = 1,
                    hasNextPage = contentResult?.hasNextPage ?: false,
                    diagnostic = contentResult?.diagnostic,
                )
            }.onFailure { error ->
                _state.value = State(
                    entryId = entryId,
                    error = error.message ?: "No se pudo cargar el contenido",
                )
            }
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
    )
}
