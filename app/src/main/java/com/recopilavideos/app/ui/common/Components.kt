package com.recopilavideos.app.ui.common

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Pending
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.recopilavideos.app.data.db.VideoEntity
import com.recopilavideos.app.data.db.VideoWithDetails
import com.recopilavideos.app.data.model.Platform
import com.recopilavideos.app.data.model.UploadStatus
import java.io.File

/** Modelo de imagen de la miniatura: copia local si existe, si no la URL remota. */
fun VideoEntity.thumbnailModel(): Any? =
    localThumbnailPath?.let { File(it) }?.takeIf { it.exists() } ?: thumbnailUrl

@Composable
fun VideoThumbnail(
    video: VideoEntity,
    modifier: Modifier = Modifier,
    cornerRadius: Int = 12,
) {
    val shape = RoundedCornerShape(cornerRadius.dp)
    Box(
        modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        val model = video.thumbnailModel()
        if (model != null) {
            SubcomposeAsyncImage(
                model = model,
                contentDescription = "Miniatura de ${video.title}",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                loading = { ThumbPlaceholder() },
                error = { ThumbPlaceholder() },
            )
        } else {
            ThumbPlaceholder()
        }
    }
}

@Composable
private fun ThumbPlaceholder() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Icon(
            Icons.Outlined.Movie, contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(40.dp)
        )
    }
}

fun platformColor(platform: Platform): Color = when (platform) {
    Platform.YOUTUBE -> Color(0xFFD32F2F)
    Platform.INSTAGRAM -> Color(0xFFC13584)
    Platform.TIKTOK -> Color(0xFF111111)
    Platform.X -> Color(0xFF1D1D1F)
    Platform.LOCAL -> Color(0xFF6D4C41)
    Platform.WEB -> Color(0xFF1565C0)
}

@Composable
fun PlatformBadge(platform: Platform, modifier: Modifier = Modifier) {
    Surface(
        color = platformColor(platform),
        contentColor = Color.White,
        shape = RoundedCornerShape(6.dp),
        modifier = modifier
    ) {
        Text(
            platform.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

fun statusIcon(status: UploadStatus): ImageVector = when (status) {
    UploadStatus.PENDING_IMPORT -> Icons.Outlined.Inventory2
    UploadStatus.PREPARING -> Icons.Outlined.HourglassTop
    UploadStatus.PENDING_UPLOAD -> Icons.Outlined.Pending
    UploadStatus.UPLOADING -> Icons.Outlined.CloudUpload
    UploadStatus.PROCESSING -> Icons.Outlined.Sync
    UploadStatus.UPLOADED -> Icons.Outlined.CheckCircle
    UploadStatus.ERROR -> Icons.Outlined.ErrorOutline
    UploadStatus.REQUIRES_AUTH -> Icons.Outlined.Key
}

@Composable
fun statusColors(status: UploadStatus): Pair<Color, Color> {
    val cs = MaterialTheme.colorScheme
    return when (status) {
        UploadStatus.UPLOADED -> Color(0xFF1B5E20).copy(alpha = 0.15f) to Color(0xFF2E7D32)
        UploadStatus.ERROR -> cs.errorContainer to cs.onErrorContainer
        UploadStatus.REQUIRES_AUTH -> Color(0xFFFFE082).copy(alpha = 0.5f) to Color(0xFF8D5A00)
        UploadStatus.UPLOADING, UploadStatus.PROCESSING, UploadStatus.PREPARING ->
            cs.primaryContainer to cs.onPrimaryContainer
        else -> cs.surfaceContainerHighest to cs.onSurfaceVariant
    }
}

@Composable
fun StatusChip(status: UploadStatus, modifier: Modifier = Modifier, compact: Boolean = false) {
    val (bg, fg) = statusColors(status)
    Surface(color = bg, contentColor = fg, shape = RoundedCornerShape(50), modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            Icon(statusIcon(status), contentDescription = null, modifier = Modifier.size(14.dp))
            if (!compact) {
                Spacer(Modifier.width(4.dp))
                Text(status.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun FavoriteButton(favorite: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onToggle, modifier = modifier) {
        Icon(
            if (favorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder,
            contentDescription = if (favorite) "Quitar de favoritos" else "Añadir a favoritos",
            tint = if (favorite) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun UploadProgress(video: VideoEntity, modifier: Modifier = Modifier) {
    val total = video.fileSizeBytes ?: 0
    if (video.uploadStatus == UploadStatus.UPLOADING && total > 0) {
        val fraction = (video.uploadedBytes.toFloat() / total).coerceIn(0f, 1f)
        Column(modifier) {
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
            Text(
                "${(fraction * 100).toInt()} % · ${formatBytes(video.uploadedBytes)} de ${formatBytes(total)} · ${formatSpeed(video.uploadSpeedBps)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    } else if (video.uploadStatus == UploadStatus.PREPARING || video.uploadStatus == UploadStatus.PROCESSING) {
        LinearProgressIndicator(modifier = modifier.fillMaxWidth())
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoGridCard(
    item: VideoWithDetails,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val v = item.video
    Card(
        onClick = onClick,
        modifier = modifier.animateContentSize(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Box {
            VideoThumbnail(v, Modifier.fillMaxWidth().aspectRatio(16f / 10f), cornerRadius = 0)
            PlatformBadge(v.platform, Modifier.align(Alignment.TopStart).padding(8.dp))
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)
            ) {
                FavoriteButton(v.favorite, onToggleFavorite, Modifier.size(36.dp))
            }
        }
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(v.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            CategoryLine(item)
            if (item.hashtags.isNotEmpty()) {
                Text(
                    item.hashtags.joinToString(" ") { "#${it.name}" },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            StatusChip(v.uploadStatus)
            UploadProgress(v)
        }
    }
}

@Composable
fun CategoryLine(item: VideoWithDetails) {
    val text = listOfNotNull(item.category?.name, item.subcategory?.name).joinToString(" › ")
    Text(
        text.ifEmpty { "Sin categoría" },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1, overflow = TextOverflow.Ellipsis
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoListRow(
    item: VideoWithDetails,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val v = item.video
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            VideoThumbnail(v, Modifier.width(132.dp).aspectRatio(16f / 10f), cornerRadius = 10)
            Column(
                Modifier.weight(1f).padding(horizontal = 10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(v.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                CategoryLine(item)
                if (item.hashtags.isNotEmpty()) {
                    Text(
                        item.hashtags.joinToString(" ") { "#${it.name}" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    PlatformBadge(v.platform, Modifier.align(Alignment.CenterVertically))
                    StatusChip(v.uploadStatus, compact = false)
                }
                UploadProgress(v)
            }
            FavoriteButton(v.favorite, onToggleFavorite)
        }
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(text, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (action != null) {
            Spacer(Modifier.height(8.dp))
            action()
        }
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = { onConfirm(); onDismiss() }) {
                Text(confirmLabel, color = if (destructive) MaterialTheme.colorScheme.error else Color.Unspecified)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
fun TextFieldDialog(
    title: String,
    label: String,
    initial: String = "",
    confirmLabel: String = "Guardar",
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(value = value, onValueChange = { value = it }, label = { Text(label) }, singleLine = true)
        },
        confirmButton = {
            TextButton(enabled = value.isNotBlank(), onClick = { onConfirm(value.trim()); onDismiss() }) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(top = 16.dp, bottom = 6.dp)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HashtagChips(names: List<String>, onClick: ((String) -> Unit)? = null) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        names.forEach { name ->
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = if (onClick != null) Modifier.clip(RoundedCornerShape(50)).clickable { onClick(name) } else Modifier
            ) {
                Text("#$name", style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
            }
        }
    }
}
