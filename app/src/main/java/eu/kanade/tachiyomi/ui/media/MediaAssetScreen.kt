package eu.kanade.tachiyomi.ui.media

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import coil3.compose.AsyncImage
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.domain.media.interactor.GetMediaAsset
import eu.kanade.presentation.util.Screen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import tachiyomi.domain.media.model.MediaEntry
import tachiyomi.domain.media.repository.MediaEntryRepository
import androidx.media3.common.MediaItem as PlayerMediaItem

class MediaAssetScreen(
    private val entryId: Long,
) : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModel = metroViewModel<MediaAssetViewModel>()
        val state by viewModel.state.collectAsStateWithLifecycle()

        LaunchedEffect(entryId) {
            viewModel.load(entryId)
        }

        MediaAssetContent(
            state = state,
            onBack = navigator::pop,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MediaAssetContent(
    state: MediaAssetViewModel.State,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val entry = state.entry
    val asset = state.asset
    val player = androidx.compose.runtime.remember(asset, entry?.type) {
        if (asset == null || entry?.type != "VIDEO") {
            null
        } else {
            createMediaPlayer(context, asset.url, asset.headers)
        }
    }

    DisposableEffect(player) {
        onDispose { player?.release() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(entry?.title ?: "Contenido multimedia") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Text("←", style = MaterialTheme.typography.titleLarge)
                    }
                },
                actions = {
                    if (entry != null && asset != null && entry.type != "COLLECTION") {
                        IconButton(onClick = { downloadMedia(context, entry, asset) }) {
                            Text("↓", style = MaterialTheme.typography.titleLarge)
                        }
                    }
                },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            when {
                state.isLoading -> CircularProgressIndicator()
                state.error != null -> Text(state.error, color = Color.White)
                entry?.type == "IMAGE" && asset != null -> {
                    AsyncImage(
                        model = asset.url,
                        contentDescription = entry.title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                entry?.type == "VIDEO" && player != null -> {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { viewContext ->
                            PlayerView(viewContext).apply {
                                this.player = player
                                useController = true
                            }
                        },
                        update = { it.player = player },
                    )
                }
                else -> Text("Este tipo de contenido todavía no tiene un visor.", color = Color.White)
            }
        }
    }
}

private fun downloadMedia(
    context: Context,
    entry: MediaEntry,
    asset: eu.kanade.tachiyomi.source.media.MediaAsset,
) {
    val extension = when (entry.type) {
        "VIDEO" -> asset.url.substringBefore('?').substringAfterLast('.', "mp4")
            .takeIf { it.length in 2..5 } ?: "mp4"
        else -> asset.url.substringBefore('?').substringAfterLast('.', "jpg")
            .takeIf { it.length in 2..5 } ?: "jpg"
    }
    val videoFileName = if (entry.type == "VIDEO") {
        Uri.parse(asset.url).lastPathSegment?.substringBeforeLast('.')?.takeIf(String::isNotBlank)
    } else {
        null
    }
    val baseName = videoFileName
        ?: entry.title?.takeIf(String::isNotBlank)
        ?: "HKO-${entry.type.lowercase()}"
    val safeName = baseName.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(100)
    val fileName = if (safeName.substringAfterLast('.', "").equals(extension, ignoreCase = true)) {
        safeName
    } else {
        "$safeName.$extension"
    }
    val request = DownloadManager.Request(Uri.parse(asset.url))
        .setTitle(fileName)
        .setDescription("Descargando desde HKO-Videos")
        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
    asset.headers.forEach { (name, value) -> request.addRequestHeader(name, value) }
    asset.mimeType?.let(request::setMimeType)

    val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    manager.enqueue(request)
    Toast.makeText(context, "Descarga iniciada: $fileName", Toast.LENGTH_SHORT).show()
}

private fun createMediaPlayer(
    context: Context,
    url: String,
    headers: Map<String, String>,
): ExoPlayer {
    val httpFactory = DefaultHttpDataSource.Factory()
        .setDefaultRequestProperties(headers)
    val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)
    return ExoPlayer.Builder(context)
        .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
        .build()
        .apply {
            setMediaItem(PlayerMediaItem.fromUri(url))
            prepare()
            playWhenReady = true
        }
}

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class MediaAssetViewModel(
    private val repository: MediaEntryRepository,
    private val getMediaAsset: GetMediaAsset,
) : ViewModel() {

    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()

    fun load(entryId: Long) {
        viewModelScope.launch {
            _state.value = State(isLoading = true)
            runCatching {
                val entry = repository.getById(entryId)
                    ?: error("No se encontró este elemento")
                entry to getMediaAsset.await(entry)
            }.onSuccess { (entry, asset) ->
                _state.value = State(entry = entry, asset = asset)
            }.onFailure { error ->
                _state.value = State(error = error.message ?: "No se pudo abrir el contenido")
            }
        }
    }

    data class State(
        val entry: MediaEntry? = null,
        val asset: eu.kanade.tachiyomi.source.media.MediaAsset? = null,
        val isLoading: Boolean = false,
        val error: String? = null,
    )
}
