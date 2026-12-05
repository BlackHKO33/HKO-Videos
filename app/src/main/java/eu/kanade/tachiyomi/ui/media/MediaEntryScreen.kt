package eu.kanade.tachiyomi.ui.media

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
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import coil3.compose.AsyncImage
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.ui.media.MediaEntryViewModel
import tachiyomi.domain.media.model.MediaEntry

class MediaEntryScreen(
    private val entryId: Long? = null,
    private val sourceId: String? = null,
    private val collectionUrl: String? = null,
    private val collectionTitle: String? = null,
) : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModel = metroViewModel<MediaEntryViewModel>()
        val state by viewModel.state.collectAsStateWithLifecycle()

        LaunchedEffect(entryId, sourceId, collectionUrl) {
            if (entryId != null) {
                entryId?.let(viewModel::load)
            } else if (sourceId != null && collectionUrl != null) {
                viewModel.loadCollection(sourceId, collectionUrl, collectionTitle)
            }
        }

        MediaEntryContent(
            state = state,
            onBack = navigator::pop,
            onOpen = { child ->
                if (child.type == "COLLECTION") {
                    navigator.push(MediaEntryScreen(child.id))
                } else {
                    navigator.push(MediaAssetScreen(child.id))
                }
            },
            onRetry = { entryId?.let(viewModel::load) },
            onLoadMore = viewModel::loadNextPage,
            onDownloadAll = viewModel::downloadCollection,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MediaEntryContent(
    state: MediaEntryViewModel.State,
    onBack: () -> Unit,
    onOpen: (MediaEntry) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onDownloadAll: () -> Unit,
) {
    var selectedTab by remember(state.entry?.id) { mutableStateOf(0) }
    val imageChildren = state.children.filter { it.type == "IMAGE" }
    val videoChildren = state.children.filter { it.type == "VIDEO" }
    val visibleChildren = if (selectedTab == 0) imageChildren else videoChildren

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.entry?.title ?: "Contenido multimedia") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Text("←", style = MaterialTheme.typography.titleLarge)
                    }
                },
            )
        },
    ) { padding ->
        when {
            state.isLoading -> CircularProgressIndicator(modifier = Modifier.padding(padding))
            state.error != null -> Column(
                modifier = Modifier.padding(padding).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(state.error)
                Text("Reintentar", modifier = Modifier.clickable(onClick = onRetry))
            }
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    state.entry?.thumbnailUrl?.takeIf(String::isNotBlank)?.let { thumbnail ->
                        AsyncImage(
                            model = thumbnail,
                            contentDescription = state.entry.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().height(200.dp),
                        )
                    }
                    state.entry?.description?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                }
                if (state.entry?.type == "COLLECTION") {
                    item {
                        Button(
                            onClick = onDownloadAll,
                            enabled = !state.isDownloading && state.children.isNotEmpty() && !state.isDownloaded,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (state.isDownloading) {
                                CircularProgressIndicator()
                                Text("Descargando ${state.downloadCompleted}/${state.downloadTotal}")
                            } else {
                                Text(if (state.isDownloaded) "✓ Álbum descargado" else "Descargar álbum completo")
                            }
                        }
                        state.downloadMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                        state.downloadError?.let {
                            Text(
                                it,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
                item {
                    TabRow(selectedTabIndex = selectedTab) {
                        Tab(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            text = { Text("Imágenes (${imageChildren.size})") },
                        )
                        Tab(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            text = { Text("Vídeos (${videoChildren.size})") },
                        )
                    }
                }
                items(visibleChildren, key = { it.id }) { child ->
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { onOpen(child) },
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            if (!child.thumbnailUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = child.thumbnailUrl,
                                    contentDescription = child.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxWidth().height(160.dp),
                                )
                            }
                            Text(
                                child.title?.takeIf(String::isNotBlank)
                                    ?: child.url.substringAfterLast('/').ifBlank { "Sin título" },
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                child.type.lowercase().replaceFirstChar(Char::uppercase),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
                if (state.entry?.type == "COLLECTION" && visibleChildren.isEmpty()) {
                    item {
                        Text(
                            if (selectedTab == 0) {
                                "Este álbum no contiene imágenes detectadas."
                            } else {
                                "Este álbum no contiene vídeos detectados."
                            },
                        )
                        if (selectedTab == 1) {
                            state.diagnostic?.let { diagnostic ->
                                Text(
                                    diagnostic,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                if (state.hasNextPage) {
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            state.paginationError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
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
