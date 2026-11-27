package eu.kanade.tachiyomi.ui.videos

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color as AndroidColor
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.graphics.res.animatedVectorResource
import androidx.compose.animation.graphics.res.rememberAnimatedVectorPainter
import androidx.compose.animation.graphics.vector.AnimatedImageVector
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import tachiyomi.presentation.core.components.material.Scaffold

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
        var videoUris by rememberSaveable { mutableStateOf(emptyList<String>()) }
        var selectedUri by rememberSaveable { mutableStateOf<String?>(null) }
        var uriToDelete by rememberSaveable { mutableStateOf<String?>(null) }
        var isFullscreen by rememberSaveable { mutableStateOf(false) }
        var playerControlsVisible by remember { mutableStateOf(true) }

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

                if (videoUris.isEmpty()) {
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
                } else {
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
                    modifier = if (isFullscreen) Modifier.fillMaxSize() else Modifier.fillMaxWidth(),
                    shape = if (isFullscreen) MaterialTheme.shapes.extraSmall else MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Box(
                        modifier = if (isFullscreen) Modifier.fillMaxSize() else Modifier.padding(16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        AndroidView(
                            modifier = if (isFullscreen) {
                                Modifier.fillMaxSize()
                            } else {
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                            },
                            factory = { viewContext ->
                                PlayerView(viewContext).apply {
                                    this.player = player
                                    useController = true
                                    setShowRewindButton(true)
                                    setShowFastForwardButton(true)
                                    val fullscreenButton = TextView(viewContext).apply {
                                        text = "⛶"
                                        textSize = 26f
                                        setTextColor(AndroidColor.WHITE)
                                        gravity = Gravity.CENTER
                                        tag = "fullscreen_button"
                                        setPadding(
                                            8.dpToPx(viewContext),
                                            4.dpToPx(viewContext),
                                            8.dpToPx(viewContext),
                                            4.dpToPx(viewContext),
                                        )
                                        setOnClickListener { isFullscreen = !isFullscreen }
                                        visibility = if (playerControlsVisible) View.VISIBLE else View.GONE
                                    }
                                    addView(
                                        fullscreenButton,
                                        FrameLayout.LayoutParams(
                                            FrameLayout.LayoutParams.WRAP_CONTENT,
                                            FrameLayout.LayoutParams.WRAP_CONTENT,
                                            Gravity.BOTTOM or Gravity.END,
                                        ).apply {
                                            marginEnd = 64.dpToPx(viewContext)
                                            bottomMargin = 4.dpToPx(viewContext)
                                        },
                                    )
                                    setControllerVisibilityListener(
                                        object : PlayerView.ControllerVisibilityListener {
                                            override fun onVisibilityChanged(visibility: Int) {
                                                playerControlsVisible = visibility == View.VISIBLE
                                                fullscreenButton.visibility =
                                                    if (playerControlsVisible) View.VISIBLE else View.GONE
                                            }
                                        },
                                    )
                                }
                            },
                            update = {
                                it.player = player
                            },
                        )
                        if (!isFullscreen) {
                            IconButton(
                                onClick = {
                                    isFullscreen = false
                                    selectedUri = null
                                },
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(8.dp),
                            ) {
                                Text(
                                    text = "×",
                                    fontSize = 32.sp,
                                    color = Color.White,
                                )
                            }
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
