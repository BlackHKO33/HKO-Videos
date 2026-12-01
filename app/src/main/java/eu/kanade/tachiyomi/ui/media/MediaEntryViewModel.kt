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

    fun load(entryId: Long) {
        viewModelScope.launch {
            _state.value = State(isLoading = true)
            runCatching {
                val entry = repository.getById(entryId)
                    ?: error("No se encontró este elemento")
                if (entry.type == "COLLECTION") {
                    runCatching { syncMediaCatalog.getContent(entry, page = 1) }
                }
                entry to repository.getChildren(entry.id)
            }.onSuccess { (entry, children) ->
                _state.value = State(
                    entry = entry,
                    children = children,
                    isLoading = false,
                )
            }.onFailure { error ->
                _state.value = State(
                    isLoading = false,
                    error = error.message ?: "No se pudo cargar el contenido",
                )
            }
        }
    }

    @Immutable
    data class State(
        val entry: MediaEntry? = null,
        val children: List<MediaEntry> = emptyList(),
        val isLoading: Boolean = false,
        val error: String? = null,
    )
}
