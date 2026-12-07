package eu.kanade.tachiyomi.ui.browse.source

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import coil3.compose.AsyncImage
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.ui.media.MediaAssetScreen
import eu.kanade.tachiyomi.ui.media.MediaEntryScreen
import tachiyomi.domain.media.model.MediaEntry

class MediaSourcesScreen(private val initialSourceId: String? = null) : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModel = metroViewModel<MediaSourcesViewModel>()
        val state by viewModel.state.collectAsStateWithLifecycle()
        val selectedSource = state.selectedSource

        LaunchedEffect(initialSourceId, state.sources) {
            if (initialSourceId != null && selectedSource == null && state.sources.any { it.id == initialSourceId }) {
                viewModel.openSource(initialSourceId)
            }
        }

        MediaSourcesContent(
            state = state,
            onBack = {
                if (initialSourceId != null) {
                    navigator.pop()
                } else if (selectedSource != null) {
                    viewModel.closeSource()
                } else {
                    navigator.pop()
                }
            },
            onOpenSource = viewModel::openSource,
            onLoadMore = viewModel::loadNextPage,
            onOpenEntry = { entry ->
                if (entry.type == "COLLECTION") {
                    navigator.push(MediaEntryScreen(entry.id))
                } else {
                    navigator.push(MediaAssetScreen(entry.id))
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MediaSourcesContent(
    state: MediaSourcesViewModel.State,
    onBack: () -> Unit,
    onOpenSource: (String) -> Unit,
    onLoadMore: () -> Unit,
    onOpenEntry: (MediaEntry) -> Unit,
) {
    val source = state.selectedSource
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(source?.name ?: "Fuentes multimedia") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Text("←", style = MaterialTheme.typography.titleLarge)
                    }
                },
            )
        },
    ) { padding ->
        when {
            source == null && state.sources.isEmpty() -> {
                Column(modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
                    Text("No hay extensiones con fuentes multimedia instaladas.")
                }
            }
            source == null -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(state.sources, key = { it.id }) { mediaSource ->
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { onOpenSource(mediaSource.id) },
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(mediaSource.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    listOf(mediaSource.lang, mediaSource.baseUrl)
                                        .filter(String::isNotBlank)
                                        .joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
            state.isLoading -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    verticalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
            state.error != null -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(state.error, color = MaterialTheme.colorScheme.error)
                    Button(onClick = { onOpenSource(source.id) }) { Text("Reintentar") }
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(state.entries, key = { it.id }) { entry ->
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { onOpenEntry(entry) },
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                if (!entry.thumbnailUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = entry.thumbnailUrl,
                                        contentDescription = entry.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxWidth().height(170.dp),
                                    )
                                }
                                Text(
                                    entry.title?.takeIf(String::isNotBlank)
                                        ?: entry.url.substringAfterLast('/').ifBlank { "Sin título" },
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    entry.type.lowercase().replaceFirstChar(Char::uppercase),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    if (state.entries.isEmpty()) {
                        item { Text("Esta fuente no devolvió elementos populares.") }
                    }
                    if (state.hasNextPage) {
                        item {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                state.paginationError?.let {
                                    Text(it, color = MaterialTheme.colorScheme.error)
                                }
                                Button(
                                    onClick = onLoadMore,
                                    enabled = !state.isLoadingMore,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    if (state.isLoadingMore) {
                                        CircularProgressIndicator()
                                    } else {
                                        Text("Cargar más")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
