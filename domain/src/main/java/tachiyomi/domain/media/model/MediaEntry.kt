package tachiyomi.domain.media.model

data class MediaEntry(
    val id: Long,
    val sourceId: String,
    val remoteId: String,
    val url: String,
    val parentId: Long?,
    val type: String,
    val title: String?,
    val thumbnailUrl: String?,
    val description: String?,
    val mimeType: String?,
    val localUri: String?,
    val favoriteAt: Long?,
    val order: Long,
)
