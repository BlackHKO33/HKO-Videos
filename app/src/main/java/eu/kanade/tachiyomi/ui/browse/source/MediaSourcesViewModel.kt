package eu.kanade.tachiyomi.ui.browse.source

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import eu.kanade.domain.media.interactor.SyncMediaCatalog
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.source.media.MediaSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tachiyomi.domain.media.model.MediaEntry

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class MediaSourcesViewModel(
    extensionManager: ExtensionManager,
    private val syncMediaCatalog: SyncMediaCatalog,
) : ViewModel() {

    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            extensionManager.loadedMediaSourcesFlow.collect { sources ->
                _state.update { it.copy(sources = sources) }
            }
        }
    }

    fun openSource(sourceId: String) {
        val source = _state.value.sources.firstOrNull { it.id == sourceId } ?: return
        viewModelScope.launch {
            _state.value = State(
                sources = _state.value.sources,
                selectedSource = source,
                isLoading = true,
            )
            runCatching { syncMediaCatalog.getPopular(sourceId, page = 1) }
                .onSuccess { result ->
                    _state.update {
                        it.copy(
                            entries = result.entries,
                            page = 1,
                            hasNextPage = result.hasNextPage,
                            isLoading = false,
                            error = null,
                        )
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            isLoading = false,
                            error = error.message ?: "No se pudo cargar el catálogo",
                        )
                    }
                }
        }
    }

    fun closeSource() {
        _state.update {
            State(sources = it.sources)
        }
    }

    fun loadNextPage() {
        val current = _state.value
        val source = current.selectedSource ?: return
        if (!current.hasNextPage || current.isLoadingMore || current.isLoading) return

        viewModelScope.launch {
            _state.update { it.copy(isLoadingMore = true, paginationError = null) }
            runCatching { syncMediaCatalog.getPopular(source.id, page = current.page + 1) }
                .onSuccess { result ->
                    _state.update {
                        it.copy(
                            entries = (it.entries + result.entries).distinctBy(MediaEntry::id),
                            page = current.page + 1,
                            hasNextPage = result.hasNextPage,
                            isLoadingMore = false,
                        )
                    }
                }
                .onFailure { error ->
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
        val sources: List<MediaSource> = emptyList(),
        val selectedSource: MediaSource? = null,
        val entries: List<MediaEntry> = emptyList(),
        val page: Int = 0,
        val hasNextPage: Boolean = false,
        val isLoading: Boolean = false,
        val isLoadingMore: Boolean = false,
        val error: String? = null,
        val paginationError: String? = null,
    )
}
