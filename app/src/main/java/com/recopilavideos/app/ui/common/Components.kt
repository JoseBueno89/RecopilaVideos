package com.recopilavideos.app.ui.common

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import com.recopilavideos.app.data.db.VideoEntity
import com.recopilavideos.app.data.db.VideoWithDetails
import com.recopilavideos.app.data.model.Platform
import com.recopilavideos.app.data.model.UploadStatus
import com.recopilavideos.app.ui.theme.Brand
import java.io.File

/** Modelo de imagen de la miniatura: copia local si existe, si no la URL remota. */
fun VideoEntity.thumbnailModel(): Any? =
    localThumbnailPath?.let { File(it) }?.takeIf { it.exists() } ?: thumbnailUrl

/** Tarjeta de la app: superficie blanca, borde fino y esquinas amplias. */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    highlighted: Boolean = false,
    color: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val border = BorderStroke(
        if (highlighted) 1.5.dp else 1.dp,
        if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    )
    val shape = MaterialTheme.shapes.large
    if (onClick != null) {
        Surface(onClick = onClick, modifier = modifier, shape = shape, color = color, border = border) {
            Column(Modifier.padding(contentPadding), content = content)
        }
    } else {
        Surface(modifier = modifier, shape = shape, color = color, border = border) {
            Column(Modifier.padding(contentPadding), content = content)
        }
    }
}

@Composable
fun VideoThumbnail(
    video: VideoEntity,
    modifier: Modifier = Modifier,
    cornerRadius: Int = 16,
) {
    val shape = RoundedCornerShape(cornerRadius.dp)
    Box(
        modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceVariant),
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
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier.size(36.dp)
        )
    }
}

fun platformColor(platform: Platform): Color = when (platform) {
    Platform.YOUTUBE -> Color(0xFFD32F2F)
    Platform.INSTAGRAM -> Color(0xFFB4317E)
    Platform.TIKTOK -> Color(0xFF151515)
    Platform.X -> Color(0xFF222222)
    Platform.LOCAL -> Brand.Navy
    Platform.WEB -> Color(0xFF1565C0)
}

fun platformShort(platform: Platform): String = when (platform) {
    Platform.YOUTUBE -> "YouTube"
    Platform.INSTAGRAM -> "Instagram"
    Platform.TIKTOK -> "TikTok"
    Platform.X -> "X"
    Platform.LOCAL -> "Archivo"
    Platform.WEB -> "Web"
}

/** Insignia compacta de plataforma (estilo etiqueta de línea). */
@Composable
fun PlatformBadge(platform: Platform, modifier: Modifier = Modifier) {
    Surface(
        color = platformColor(platform),
        contentColor = Color.White,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
    ) {
        Text(
            platformShort(platform),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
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

/** Texto corto del estado para espacios reducidos. */
fun statusShort(status: UploadStatus): String = when (status) {
    UploadStatus.PENDING_IMPORT -> "Sin archivo"
    UploadStatus.PREPARING -> "Preparando"
    UploadStatus.PENDING_UPLOAD -> "Por subir"
    UploadStatus.UPLOADING -> "Subiendo"
    UploadStatus.PROCESSING -> "Procesando"
    UploadStatus.UPLOADED -> "En YouTube"
    UploadStatus.ERROR -> "Error"
    UploadStatus.REQUIRES_AUTH -> "Autorizar"
}

@Composable
fun statusColors(status: UploadStatus): Pair<Color, Color> {
    val cs = MaterialTheme.colorScheme
    return when (status) {
        UploadStatus.UPLOADED -> Brand.Success.copy(alpha = 0.12f) to Brand.Success
        UploadStatus.ERROR -> cs.errorContainer to cs.onErrorContainer
        UploadStatus.REQUIRES_AUTH -> Color(0xFFFFE9C7) to Brand.Warning
        UploadStatus.UPLOADING, UploadStatus.PROCESSING, UploadStatus.PREPARING ->
            cs.secondaryContainer to cs.onSecondaryContainer
        else -> cs.surfaceContainer to cs.onSurfaceVariant
    }
}

@Composable
fun StatusChip(status: UploadStatus, modifier: Modifier = Modifier, short: Boolean = false) {
    val (bg, fg) = statusColors(status)
    Surface(color = bg, contentColor = fg, shape = RoundedCornerShape(50), modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Icon(statusIcon(status), contentDescription = null, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                if (short) statusShort(status) else status.label,
                style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun FavoriteButton(favorite: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onToggle, modifier = modifier) {
        Icon(
            if (favorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder,
            contentDescription = if (favorite) "Quitar de favoritos" else "Añadir a favoritos",
            tint = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Botón de favorito flotante sobre una miniatura. */
@Composable
fun FavoriteBubble(favorite: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onToggle,
        shape = CircleShape,
        color = Color.White.copy(alpha = 0.92f),
        modifier = modifier.size(36.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                if (favorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder,
                contentDescription = if (favorite) "Quitar de favoritos" else "Añadir a favoritos",
                tint = if (favorite) Brand.Crimson else Brand.Ink,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun UploadProgress(video: VideoEntity, modifier: Modifier = Modifier) {
    val total = video.fileSizeBytes ?: 0
    if (video.uploadStatus == UploadStatus.UPLOADING && total > 0) {
        val fraction = (video.uploadedBytes.toFloat() / total).coerceIn(0f, 1f)
        Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)),
                strokeCap = StrokeCap.Round,
                trackColor = MaterialTheme.colorScheme.surfaceContainer,
            )
            Text(
                "${(fraction * 100).toInt()} % · ${formatBytes(video.uploadedBytes)} de ${formatBytes(total)} · ${formatSpeed(video.uploadSpeedBps)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    } else if (video.uploadStatus == UploadStatus.PREPARING || video.uploadStatus == UploadStatus.PROCESSING) {
        LinearProgressIndicator(
            modifier = modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)),
            strokeCap = StrokeCap.Round,
            trackColor = MaterialTheme.colorScheme.surfaceContainer,
        )
    }
}

@Composable
fun VideoGridCard(
    item: VideoWithDetails,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val v = item.video
    AppCard(onClick = onClick, modifier = modifier.animateContentSize()) {
        Box(Modifier.padding(8.dp)) {
            VideoThumbnail(v, Modifier.fillMaxWidth().aspectRatio(16f / 10f), cornerRadius = 16)
            PlatformBadge(v.platform, Modifier.align(Alignment.TopStart).padding(8.dp))
            FavoriteBubble(v.favorite, onToggleFavorite, Modifier.align(Alignment.TopEnd).padding(6.dp))
        }
        Column(
            Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                v.title.ifBlank { "Sin título" }, style = MaterialTheme.typography.titleSmall,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            CategoryLine(item)
            if (item.hashtags.isNotEmpty()) {
                Text(
                    item.hashtags.joinToString(" ") { "#${it.name}" },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            StatusChip(v.uploadStatus, short = true)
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
    AppCard(onClick = onClick, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                VideoThumbnail(v, Modifier.width(120.dp).aspectRatio(16f / 11f), cornerRadius = 14)
                PlatformBadge(v.platform, Modifier.align(Alignment.BottomStart).padding(6.dp))
            }
            Column(
                Modifier.weight(1f).padding(start = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    v.title.ifBlank { "Sin título" }, style = MaterialTheme.typography.titleSmall,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                CategoryLine(item)
                if (item.hashtags.isNotEmpty()) {
                    Text(
                        item.hashtags.joinToString(" ") { "#${it.name}" },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                StatusChip(v.uploadStatus, short = true)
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
        modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(88.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(
            text, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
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
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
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
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        text = {
            OutlinedTextField(
                value = value, onValueChange = { value = it }, label = { Text(label) }, singleLine = true,
                shape = MaterialTheme.shapes.medium
            )
        },
        confirmButton = {
            TextButton(enabled = value.isNotBlank(), onClick = { onConfirm(value.trim()); onDismiss() }) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

/** Título de sección en mayúsculas con espaciado (estilo «MIS TRAYECTOS»). */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, topPadding: Dp = 20.dp) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 1.2.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(top = topPadding, bottom = 8.dp)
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
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = if (onClick != null) Modifier.clip(RoundedCornerShape(50)).clickable { onClick(name) } else Modifier
            ) {
                Text(
                    "#$name", style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}
