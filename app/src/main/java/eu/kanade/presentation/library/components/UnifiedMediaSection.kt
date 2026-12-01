package eu.kanade.presentation.library.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import tachiyomi.domain.media.model.MediaEntry

/**
 * First presentation layer for entries stored by the unified media repository.
 * Artwork and navigation are intentionally added in later steps.
 */
@Composable
fun UnifiedMediaSection(
    entries: List<MediaEntry>,
    modifier: Modifier = Modifier,
    onClick: (Long) -> Unit,
) {
    if (entries.isEmpty()) return

    Column(modifier = modifier.padding(vertical = 8.dp)) {
        Text(
            text = "Multimedia",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(entries, key = { it.id }) { entry ->
                Card(modifier = Modifier.clickable { onClick(entry.id) }) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (!entry.thumbnailUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = entry.thumbnailUrl,
                                contentDescription = entry.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.width(112.dp).height(148.dp),
                            )
                        }
                        Text(
                            text = entry.title?.takeIf(String::isNotBlank)
                                ?: entry.url.substringAfterLast('/').ifBlank { "Sin título" },
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2,
                        )
                        Text(
                            text = entry.type.lowercase().replaceFirstChar(Char::uppercase),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
