package eu.kanade.tachiyomi.ui.videos

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.graphics.res.animatedVectorResource
import androidx.compose.animation.graphics.res.rememberAnimatedVectorPainter
import androidx.compose.animation.graphics.vector.AnimatedImageVector
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import cafe.adriel.voyager.navigator.tab.LocalTabNavigator
import cafe.adriel.voyager.navigator.tab.TabOptions
import eu.kanade.presentation.util.Tab
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.source.video.VideoItem
import eu.kanade.tachiyomi.source.video.VideoSource
import mihon.app.di.AppGraph
import mihon.core.metro.metroGraph
import tachiyomi.presentation.core.components.material.Scaffold
import kotlinx.coroutines.launch

data object VideosTab : Tab {

    override val options: TabOptions
        @Composable
        get() {
            val isSelected = LocalTabNavigator.current.current.key == key
            val image = AnimatedImageVector.animatedVectorResource(R.drawable.animated_library)
            return TabOptions(
                index = 1u,
                title = "Videos",
                icon = rememberAnimatedVectorPainter(image, isSelected),
            )
        }

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val appGraph: AppGraph = remember(context) { context.metroGraph<AppGraph>() }
        val extensionManager = appGraph.extensionManager
        val scope = rememberCoroutineScope()

        LaunchedEffect(appGraph) {
            appGraph.migrateLegacyVideoLibrary.await()
        }
        val loadedExtensions by extensionManager.loadedExtensionsFlow.collectAsState(
            initial = emptyList<Extension.Loaded>(),
        )
        val videoSources = loadedExtensions
            .filterIsInstance<Extension.Loaded>()
            .flatMap { it.videoSources }
            .distinctBy { it.id }
        var selectedVideoSource by remember { mutableStateOf<VideoSource?>(null) }
        var videoSearchText by remember { mutableStateOf("") }
        var videoSearchQuery by remember { mutableStateOf("") }
        var onlineVideos by remember { mutableStateOf(emptyList<VideoItem>()) }
        var isLoadingOnlineVideos by remember { mutableStateOf(false) }
        var onlineVideoError by remember { mutableStateOf<String?>(null) }

        LaunchedEffect(selectedVideoSource, videoSearchQuery) {
            val source = selectedVideoSource ?: return@LaunchedEffect
            isLoadingOnlineVideos = true
            onlineVideoError = null
            onlineVideos = emptyList()
            try {
                onlineVideos = source.getVideos(page = 1, query = videoSearchQuery).videos
            } catch (error: Exception) {
                onlineVideoError = error.localizedMessage ?: "No se pudo cargar el catálogo"
            } finally {
                isLoadingOnlineVideos = false
            }
        }
        val preferences = remember(context) {
            context.getSharedPreferences("video_library", android.content.Context.MODE_PRIVATE)
        }
        var videoUris by remember(preferences) {
            mutableStateOf(preferences.getStringSet("video_uris", emptySet()).orEmpty().toList())
        }
        var selectedUri by rememberSaveable { mutableStateOf<String?>(null) }
        var uriToDelete by rememberSaveable { mutableStateOf<String?>(null) }
        var isFullscreen by rememberSaveable { mutableStateOf(false) }
        var isVideoEnded by rememberSaveable(selectedUri) { mutableStateOf(false) }
        var videoAspectRatio by remember(selectedUri) { mutableStateOf(16f / 9f) }

        LaunchedEffect(videoUris) {
            preferences.edit().putStringSet("video_uris", videoUris.toSet()).apply()
        }

        val picker = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenMultipleDocuments(),
        ) { uris ->
            uris.forEach { uri ->
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
            }
            videoUris = (videoUris + uris.map(Uri::toString)).distinct()
            uris.forEach { uri ->
                scope.launch {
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
                    val mimeType = runCatching { context.contentResolver.getType(uri) }.getOrNull()
                    runCatching {
                        appGraph.importLocalVideo.await(
                            uri = uri.toString(),
                            displayName = displayName ?: uri.lastPathSegment ?: "Video",
                            mimeType = mimeType,
                        )
                    }
                }
            }
        }

        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Videos") },
                )
            },
        ) { contentPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Button(onClick = { picker.launch(arrayOf("video/*")) }) {
                    Text("Agregar videos")
                }

                if (selectedVideoSource == null) {
                    Text("Fuentes online", style = MaterialTheme.typography.titleMedium)
                    if (videoSources.isEmpty()) {
                        Text(
                            text = "No hay fuentes de video instaladas",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            videoSources.forEach { source ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selectedVideoSource = source
                                            videoSearchText = ""
                                            videoSearchQuery = ""
                                        },
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(source.name, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            text = source.lang,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    TextButton(
                        onClick = {
                            selectedVideoSource = null
                            videoSearchText = ""
                            videoSearchQuery = ""
                        },
                    ) {
                        Text("‹ Volver a fuentes")
                    }
                    Text(selectedVideoSource?.name.orEmpty(), style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = videoSearchText,
                        onValueChange = { videoSearchText = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Buscar videos") },
                    )
                    Button(
                        onClick = { videoSearchQuery = videoSearchText.trim() },
                        enabled = !isLoadingOnlineVideos,
                    ) {
                        Text("Buscar")
                    }
                    when {
                        isLoadingOnlineVideos -> {
                            Text("Cargando catálogo…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        onlineVideoError != null -> {
                            Text(
                                onlineVideoError.orEmpty(),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        onlineVideos.isEmpty() -> {
                            Text(
                                "No se encontraron videos",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        else -> {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                onlineVideos.forEach { video ->
                                    Card(modifier = Modifier.fillMaxWidth()) {
                                        Column(modifier = Modifier.padding(12.dp)) {
                                            Text(video.title, style = MaterialTheme.typography.titleSmall)
                                            if (!video.description.isNullOrBlank()) {
                                                Text(
                                                    video.description.orEmpty(),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 3,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (selectedVideoSource == null && videoUris.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Tu biblioteca de videos está vacía",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else if (selectedVideoSource == null) {
                    Text("Mi biblioteca", style = MaterialTheme.typography.titleMedium)
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 148.dp),
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(videoUris, key = { it }) { uriString ->
                            val uri = Uri.parse(uriString)
                            val name = remember(uriString) {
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
                                } ?: uri.lastPathSegment ?: "Video"
                            }
                            Card {
                                Column {
                                    VideoThumbnail(
                                        uri = uri,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(16f / 9f)
                                            .clickable { selectedUri = uriString },
                                    )
                                    Text(
                                        text = name,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { selectedUri = uriString }
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    TextButton(
                                        onClick = { uriToDelete = uriString },
                                        modifier = Modifier.align(Alignment.End),
                                    ) {
                                        Text("Eliminar")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        val player = remember(context) { ExoPlayer.Builder(context).build() }
        DisposableEffect(player) {
            onDispose { player.release() }
        }
        LaunchedEffect(selectedUri) {
            val uri = selectedUri
            if (uri == null) {
                player.clearMediaItems()
            } else {
                player.setMediaItem(MediaItem.fromUri(uri))
                player.prepare()
                player.playWhenReady = true
            }
        }

        if (selectedUri != null) {
            val activity = context as? Activity
            val previousOrientation = remember(activity, selectedUri) { activity?.requestedOrientation }
            var controlsVisible by rememberSaveable(selectedUri) { mutableStateOf(true) }
            var showPlayerSettings by remember { mutableStateOf(false) }
            var currentPosition by remember(selectedUri) { mutableStateOf(0L) }
            var videoDuration by remember(selectedUri) { mutableStateOf(0L) }

            DisposableEffect(player, selectedUri) {
                val listener = object : androidx.media3.common.Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        isVideoEnded = playbackState == androidx.media3.common.Player.STATE_ENDED
                        if (isVideoEnded) controlsVisible = true
                    }

                    override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                        if (videoSize.width > 0 && videoSize.height > 0) {
                            videoAspectRatio = videoSize.width.toFloat() * videoSize.pixelWidthHeightRatio /
                                videoSize.height.toFloat()
                        }
                    }
                }
                player.addListener(listener)
                onDispose { player.removeListener(listener) }
            }

            LaunchedEffect(selectedUri, controlsVisible) {
                while (true) {
                    currentPosition = player.currentPosition.coerceAtLeast(0L)
                    videoDuration = player.duration.takeIf { it > 0L } ?: 0L
                    kotlinx.coroutines.delay(500)
                }
            }
            LaunchedEffect(controlsVisible, isFullscreen, selectedUri) {
                if (controlsVisible) {
                    kotlinx.coroutines.delay(3500)
                    controlsVisible = false
                }
            }

            Dialog(
                onDismissRequest = {
                    isFullscreen = false
                    selectedUri = null
                },
                properties = DialogProperties(usePlatformDefaultWidth = !isFullscreen),
            ) {
                val view = LocalView.current
                DisposableEffect(activity, selectedUri) {
                    activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    onDispose {
                        activity?.requestedOrientation =
                            previousOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    }
                }
                LaunchedEffect(activity, selectedUri, isFullscreen) {
                    activity?.requestedOrientation = if (isFullscreen) {
                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    } else {
                        ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    }
                }
                DisposableEffect(isFullscreen, view) {
                    val window = (view.parent as? DialogWindowProvider)?.window
                    if (isFullscreen && window != null) {
                        val controller = WindowCompat.getInsetsController(window, window.decorView)
                        controller.systemBarsBehavior =
                            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        controller.hide(WindowInsetsCompat.Type.systemBars())
                    } else if (window != null) {
                        WindowCompat.getInsetsController(window, window.decorView)
                            .show(WindowInsetsCompat.Type.systemBars())
                    }
                    onDispose {
                        if (window != null) {
                            WindowCompat.getInsetsController(window, window.decorView)
                                .show(WindowInsetsCompat.Type.systemBars())
                        }
                    }
                }

                Surface(
                    modifier = if (isFullscreen) {
                        Modifier.fillMaxSize()
                    } else {
                        Modifier.fillMaxWidth(
                            0.88f,
                        ).widthIn(max = 360.dp)
                    },
                    shape = if (isFullscreen) MaterialTheme.shapes.extraSmall else MaterialTheme.shapes.extraLarge,
                    color = if (isFullscreen) {
                        androidx.compose.ui.graphics.Color.Black
                    } else {
                        androidx.compose.ui.graphics.Color(0xFF202A30)
                    },
                ) {
                    Box(
                        modifier = if (isFullscreen) {
                            Modifier.fillMaxSize()
                        } else {
                            Modifier.fillMaxWidth().heightIn(
                                max = 560.dp,
                            ).aspectRatio(videoAspectRatio).padding(12.dp)
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { viewContext ->
                                PlayerView(viewContext).apply {
                                    this.player = player
                                    useController = false
                                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                                    setBackgroundColor(android.graphics.Color.BLACK)
                                    setOnClickListener { controlsVisible = !controlsVisible }
                                }
                            },
                            update = { playerView ->
                                playerView.player = player
                                playerView.useController = false
                            },
                        )

                        if (controlsVisible) {
                            VideoPlayerControls(
                                isFullscreen = isFullscreen,
                                isPlaying = player.isPlaying,
                                isEnded = isVideoEnded,
                                currentPosition = currentPosition,
                                duration = videoDuration,
                                showSettings = showPlayerSettings,
                                onPlayPause = {
                                    if (isVideoEnded) {
                                        player.seekTo(0L)
                                        player.play()
                                        isVideoEnded = false
                                    } else if (player.isPlaying) {
                                        player.pause()
                                    } else {
                                        player.play()
                                    }
                                },
                                onReplay = {
                                    player.seekTo(0L)
                                    player.play()
                                    isVideoEnded = false
                                    controlsVisible = true
                                },
                                onSeek = { position ->
                                    player.seekTo(position)
                                    currentPosition = position
                                },
                                onFullscreen = { isFullscreen = !isFullscreen },
                                onClose = {
                                    isFullscreen = false
                                    selectedUri = null
                                },
                                onRewind = { player.seekTo((player.currentPosition - 5_000L).coerceAtLeast(0L)) },
                                onForward = {
                                    player.seekTo((player.currentPosition + 15_000L).coerceAtMost(videoDuration))
                                },
                                onSettings = { showPlayerSettings = !showPlayerSettings },
                                onSpeed = { speed ->
                                    player.setPlaybackSpeed(speed)
                                    showPlayerSettings = false
                                },
                                onSurfaceTap = { controlsVisible = false },
                            )
                        }
                        if (isFullscreen && isVideoEnded) {
                            Button(
                                onClick = {
                                    player.seekTo(0L)
                                    player.play()
                                    isVideoEnded = false
                                    controlsVisible = true
                                },
                                modifier = Modifier.align(Alignment.Center),
                            ) {
                                Text("↻  Volver a reproducir")
                            }
                        }
                        if (!controlsVisible) {
                            Box(
                                modifier = Modifier.fillMaxSize().clickable { controlsVisible = true },
                            )
                        }
                    }
                }
            }
        }

        if (uriToDelete != null) {
            AlertDialog(
                onDismissRequest = { uriToDelete = null },
                title = { Text("Eliminar video") },
                text = {
                    Text(
                        "¿Querés quitar este video de tu biblioteca? El archivo original no se borrará del dispositivo.",
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val uriString = uriToDelete
                            if (uriString != null) {
                                videoUris = videoUris - uriString
                                if (selectedUri == uriString) selectedUri = null
                                runCatching {
                                    context.contentResolver.releasePersistableUriPermission(
                                        Uri.parse(uriString),
                                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                                    )
                                }
                            }
                            uriToDelete = null
                        },
                    ) {
                        Text("Eliminar")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { uriToDelete = null }) {
                        Text("Cancelar")
                    }
                },
            )
        }
    }
}

@Composable
private fun VideoPlayerControls(
    isFullscreen: Boolean,
    isPlaying: Boolean,
    isEnded: Boolean,
    currentPosition: Long,
    duration: Long,
    showSettings: Boolean,
    onPlayPause: () -> Unit,
    onReplay: () -> Unit,
    onSeek: (Long) -> Unit,
    onFullscreen: () -> Unit,
    onClose: () -> Unit,
    onRewind: () -> Unit,
    onForward: () -> Unit,
    onSettings: () -> Unit,
    onSpeed: (Float) -> Unit,
    onSurfaceTap: () -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.78f))
                .padding(horizontal = if (isFullscreen) 20.dp else 8.dp, vertical = 6.dp),
        ) {
            androidx.compose.material3.Slider(
                value = if (duration > 0L) currentPosition.coerceIn(0L, duration).toFloat() else 0f,
                onValueChange = { onSeek(it.toLong()) },
                valueRange = 0f..(duration.coerceAtLeast(1L).toFloat()),
                modifier = Modifier.fillMaxWidth(),
            )
            androidx.compose.foundation.layout.Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                if (isFullscreen) {
                    androidx.compose.foundation.layout.Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PlayerControlText(
                            if (isEnded) {
                                "↻"
                            } else if (isPlaying) {
                                "Ⅱ"
                            } else {
                                "▶"
                            },
                            if (isEnded) "Volver a reproducir" else "Pausar o reanudar",
                            if (isEnded) onReplay else onPlayPause,
                        )
                        Text(
                            text = "${formatVideoTime(currentPosition)} / ${formatVideoTime(duration)}",
                            color = androidx.compose.ui.graphics.Color.White,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    androidx.compose.foundation.layout.Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PlayerControlText("↶ 5", "Retroceder 5 segundos", onRewind)
                        PlayerControlText("15 ↷", "Adelantar 15 segundos", onForward)
                        Box {
                            PlayerControlText("⚙", "Configuración", onSettings)
                            androidx.compose.material3.DropdownMenu(
                                expanded = showSettings,
                                onDismissRequest = onSettings,
                            ) {
                                listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { speed ->
                                    androidx.compose.material3.DropdownMenuItem(
                                        text = { Text(if (speed == 1f) "Velocidad normal" else "${speed}x") },
                                        onClick = { onSpeed(speed) },
                                    )
                                }
                            }
                        }
                        PlayerControlText("⛶", "Salir de pantalla completa", onFullscreen)
                    }
                } else {
                    Text(
                        text = "${formatVideoTime(currentPosition)} / ${formatVideoTime(duration)}",
                        color = androidx.compose.ui.graphics.Color.White,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    androidx.compose.foundation.layout.Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PlayerControlText(if (isPlaying) "Ⅱ" else "▶", "Pausar o reanudar", onPlayPause)
                        PlayerControlText("⛶", "Pantalla completa", onFullscreen)
                        PlayerControlText("×", "Cerrar reproductor", onClose)
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerControlText(
    symbol: String,
    description: String,
    onClick: () -> Unit,
) {
    Text(
        text = symbol,
        color = androidx.compose.ui.graphics.Color.White,
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 5.dp, vertical = 7.dp),
    )
}

private fun formatVideoTime(milliseconds: Long): String {
    val totalSeconds = (milliseconds.coerceAtLeast(0L) / 1000L)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}

private fun Int.dpToPx(context: android.content.Context): Int =
    (this * context.resources.displayMetrics.density).toInt()

@Composable
private fun VideoThumbnail(
    uri: Uri,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val bitmap = remember(uri) {
        runCatching {
            MediaMetadataRetriever().use { retriever ->
                retriever.setDataSource(context, uri)
                retriever.getFrameAtTime(0)
            }
        }.getOrNull()
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "Miniatura del video",
            modifier = modifier,
            contentScale = ContentScale.Crop,
        )
    } else {
        Box(
            modifier = modifier,
            contentAlignment = Alignment.Center,
        ) {
            Text("▶", style = MaterialTheme.typography.headlineLarge)
        }
    }
}
