package com.recopilavideos.app.ui.video

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.recopilavideos.app.data.db.VideoEntity
import com.recopilavideos.app.data.model.UploadStatus
import com.recopilavideos.app.ui.common.ConfirmDialog
import com.recopilavideos.app.ui.common.FavoriteButton
import com.recopilavideos.app.ui.common.HashtagChips
import com.recopilavideos.app.ui.common.PlatformBadge
import com.recopilavideos.app.ui.common.SectionTitle
import com.recopilavideos.app.ui.common.StatusChip
import com.recopilavideos.app.ui.common.ThumbnailPickerFlow
import com.recopilavideos.app.ui.common.UploadProgress
import com.recopilavideos.app.ui.common.VideoThumbnail
import com.recopilavideos.app.ui.common.formatBytes
import com.recopilavideos.app.ui.common.formatDate
import com.recopilavideos.app.ui.common.formatDateTime
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VideoDetailScreen(
    vm: VideoDetailViewModel,
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
    onHashtag: (String) -> Unit,
    onCategory: (Long) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val conn by vm.connection.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val deleted by vm.deleted.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmTemp by remember { mutableStateOf(false) }

    var pendingThumbnail by remember { mutableStateOf<Uri?>(null) }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { pendingThumbnail = it }
    ThumbnailPickerFlow(
        uri = pendingThumbnail, importer = vm.importer,
        onSaved = vm::setThumbnailPath, onError = vm::message,
        onFinished = { pendingThumbnail = null }
    )
    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(vm::importFile) }
    val openDoc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::importFile) }

    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(deleted) { if (deleted) onBack() }
    LaunchedEffect(state.loading, state.item) { if (!state.loading && state.item == null && !deleted) onBack() }

    val item = state.item
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Ficha del vídeo") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Atrás") } },
                actions = {
                    if (item != null) {
                        FavoriteButton(item.video.favorite, vm::toggleFavorite)
                        IconButton(onClick = { onEdit(item.video.id) }) { Icon(Icons.Outlined.Edit, "Editar") }
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "Más opciones") }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Cambiar miniatura") }, leadingIcon = { Icon(Icons.Outlined.Image, null) },
                                    onClick = { menu = false; pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                                )
                                if (item.video.customThumbnail) {
                                    DropdownMenuItem(
                                        text = { Text("Usar miniatura automática") }, leadingIcon = { Icon(Icons.Outlined.RestartAlt, null) },
                                        onClick = { menu = false; vm.restoreThumbnail() }
                                    )
                                }
                                if (item.video.youtubeVideoId != null && item.video.localThumbnailPath != null && item.video.customThumbnail) {
                                    DropdownMenuItem(
                                        text = { Text("Enviar miniatura a YouTube") }, leadingIcon = { Icon(Icons.Outlined.CloudUpload, null) },
                                        onClick = { menu = false; vm.pushThumbnail() }
                                    )
                                }
                                if (item.video.tempFilePath != null) {
                                    DropdownMenuItem(
                                        text = { Text("Eliminar copia temporal") }, leadingIcon = { Icon(Icons.Outlined.DeleteSweep, null) },
                                        onClick = { menu = false; confirmTemp = true }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Eliminar de la biblioteca") }, leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                                    onClick = { menu = false; confirmDelete = true }
                                )
                            }
                        }
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        if (item == null) return@Scaffold
        val v = item.video
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 760.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                Box {
                    VideoThumbnail(v, Modifier.fillMaxWidth().aspectRatio(16f / 9f), cornerRadius = 16)
                    if (v.youtubeVideoId != null) {
                        Surface(
                            onClick = { openInYouTube(context, v.youtubeVideoId) },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.92f),
                            contentColor = MaterialTheme.colorScheme.onTertiary,
                            modifier = Modifier.align(Alignment.Center).size(72.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) { Icon(Icons.Outlined.PlayArrow, "Reproducir", Modifier.size(44.dp)) }
                        }
                    }
                }
                Text(v.title, style = MaterialTheme.typography.headlineSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    PlatformBadge(v.platform)
                    StatusChip(v.uploadStatus)
                }
                UploadProgress(v)
                v.lastError?.let {
                    Card(colors = CardDefaults.cardColors(
                        containerColor = if (v.uploadStatus == UploadStatus.ERROR || v.uploadStatus == UploadStatus.REQUIRES_AUTH)
                            MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainer
                    )) { Text(it, Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium) }
                }

                PrimaryActions(v, conn.isConfigured, vm, context, onOpenSettings,
                    onGallery = { pickVideo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                    onFiles = { openDoc.launch(arrayOf("video/*")) })

                SectionTitle("Clasificación")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item.category?.let { c -> OutlinedButton(onClick = { onCategory(c.id) }) { Text(c.name) } }
                    item.subcategory?.let { s -> Text("› ${s.name}", Modifier.align(Alignment.CenterVertically)) }
                    if (item.category == null) Text("Sin categoría", style = MaterialTheme.typography.bodyMedium)
                }
                if (item.hashtags.isNotEmpty()) HashtagChips(item.hashtags.map { it.name }, onHashtag)
                if (v.notes.isNotBlank()) {
                    SectionTitle("Notas")
                    Text(v.notes)
                }

                SectionTitle("Origen")
                Detail("Plataforma original", v.platform.label)
                v.originalUrl?.let { url ->
                    Detail("Enlace original", url)
                    OutlinedButton(onClick = { openUrl(context, url) }) {
                        Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(18.dp)); Text("  Abrir enlace original")
                    }
                }
                Detail("Fecha de incorporación", formatDateTime(v.addedAt))
                v.acquisitionNote?.takeIf { v.tempFilePath == null && v.youtubeVideoId == null }?.let { Detail("Obtención del archivo", it) }

                SectionTitle("Alojamiento en YouTube")
                if (v.youtubeVideoId != null) {
                    Detail("ID de YouTube", v.youtubeVideoId)
                    v.youtubeUrl?.let { Detail("URL", it) }
                    Detail("Canal de destino", v.channelId?.let { id ->
                        if (id == conn.channelId) "${conn.channelTitle ?: ""} ($id) ✓" else "$id (distinto del canal configurado)"
                    } ?: "—")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Lock, null, Modifier.size(18.dp))
                        Text("  Privacidad: ${privacyLabel(v.privacyStatus, v.linkedFromChannel)}", style = MaterialTheme.typography.bodyMedium)
                    }
                    Detail("Procesamiento", processingLabel(v.processingStatus))
                    v.uploadedAt?.let { Detail("Fecha de subida", formatDateTime(it)) }
                    v.youtubeThumbnailStatus?.let { Detail("Miniatura en YouTube", it) }
                } else {
                    Text("Todavía no está en YouTube.", style = MaterialTheme.typography.bodyMedium)
                }

                SectionTitle("Archivo")
                if (v.tempFilePath != null) {
                    Detail("Copia temporal", "${v.sourceFileName ?: File(v.tempFilePath).name} · ${formatBytes(v.fileSizeBytes ?: File(v.tempFilePath).length())}")
                    OutlinedButton(onClick = { playLocal(context, v.tempFilePath) }) {
                        Icon(Icons.Outlined.PlayArrow, null, Modifier.size(18.dp)); Text("  Ver copia local")
                    }
                } else {
                    Text(if (v.youtubeVideoId != null) "No se conserva copia local (el vídeo está en YouTube)."
                    else "Sin archivo de vídeo.", style = MaterialTheme.typography.bodyMedium)
                }
                Text("Añadido el ${formatDate(v.addedAt)}", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            "¿Eliminar de la biblioteca?",
            "Se eliminará la ficha y las copias internas de la app. No se borra nada de YouTube ni ningún archivo original de tu teléfono.",
            "Eliminar", vm::deleteVideo, { confirmDelete = false }, destructive = true
        )
    }
    if (confirmTemp) {
        val uploaded = state.item?.video?.uploadStatus == UploadStatus.UPLOADED
        ConfirmDialog(
            "¿Eliminar la copia temporal?",
            if (uploaded) "YouTube ya ha confirmado el vídeo. Se liberará espacio borrando la copia interna de la app (tu archivo original no se toca)."
            else "El vídeo aún no está confirmado en YouTube. Si eliminas la copia tendrás que volver a importarlo para subirlo. Tu archivo original no se toca.",
            "Eliminar copia", vm::deleteTempFile, { confirmTemp = false }, destructive = !uploaded
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PrimaryActions(
    v: VideoEntity,
    configured: Boolean,
    vm: VideoDetailViewModel,
    context: Context,
    onOpenSettings: () -> Unit,
    onGallery: () -> Unit,
    onFiles: () -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (v.youtubeVideoId != null) {
            Button(onClick = { openInYouTube(context, v.youtubeVideoId) }) {
                Icon(Icons.Outlined.PlayArrow, null, Modifier.size(18.dp)); Text("  Reproducir en YouTube")
            }
            FilledTonalButton(onClick = vm::verifyNow) {
                Icon(Icons.Outlined.Sync, null, Modifier.size(18.dp)); Text("  Comprobar en YouTube")
            }
        }
        when (v.uploadStatus) {
            UploadStatus.PENDING_IMPORT -> {
                FilledTonalButton(onClick = onGallery) { Icon(Icons.Outlined.PhotoLibrary, null, Modifier.size(18.dp)); Text("  Importar de la galería") }
                OutlinedButton(onClick = onFiles) { Icon(Icons.Outlined.FolderOpen, null, Modifier.size(18.dp)); Text("  Importar archivo") }
            }
            UploadStatus.PENDING_UPLOAD, UploadStatus.ERROR -> if (v.youtubeVideoId == null) {
                if (v.tempFilePath != null) {
                    Button(onClick = vm::upload) {
                        Icon(if (v.uploadStatus == UploadStatus.ERROR) Icons.Outlined.Refresh else Icons.Outlined.CloudUpload, null, Modifier.size(18.dp))
                        Text(if (v.uploadStatus == UploadStatus.ERROR) "  Reintentar subida" else "  Subir a YouTube (privado)")
                    }
                } else {
                    FilledTonalButton(onClick = onGallery) { Text("Importar de la galería") }
                    OutlinedButton(onClick = onFiles) { Text("Importar archivo") }
                }
            }
            UploadStatus.UPLOADING -> OutlinedButton(onClick = vm::cancelUpload) {
                Icon(Icons.Outlined.Pause, null, Modifier.size(18.dp)); Text("  Pausar subida")
            }
            UploadStatus.REQUIRES_AUTH -> Button(onClick = onOpenSettings) { Text("Autorizar en Ajustes") }
            else -> Unit
        }
    }
    if (!configured && v.youtubeVideoId == null && v.tempFilePath != null) {
        Text("Conecta tu cuenta de Google en Ajustes para subir este vídeo.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error)
    }
    if (v.youtubeVideoId != null) {
        Text(
            "Los vídeos privados solo se pueden ver con la cuenta propietaria del canal, por eso se abren en la app oficial de YouTube " +
                "(con pantalla completa) en lugar de en un reproductor integrado. Al volver, regresarás a esta ficha.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    HorizontalDivider(Modifier.padding(top = 4.dp))
}

@Composable
private fun Detail(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun privacyLabel(p: String?, linkedFromChannel: Boolean) = when (p) {
    "private" -> "Privado ✓"
    "unlisted" -> if (linkedFromChannel) "Oculto (vídeo ya existente en tu canal)" else "Oculto (¡revisar!)"
    "public" -> if (linkedFromChannel) "Público (vídeo ya existente en tu canal)" else "Público (¡revisar!)"
    null -> "Pendiente de comprobar"
    else -> p
}

private fun processingLabel(p: String?) = when (p) {
    "processed", "succeeded" -> "Procesado"
    "uploaded", "processing" -> "Procesando en YouTube…"
    "failed" -> "Error de procesamiento"
    "rejected" -> "Rechazado"
    "terminated" -> "Procesamiento cancelado"
    null -> "Pendiente de comprobar"
    else -> p
}

/** Abre el vídeo con la app oficial de YouTube (sesión de la cuenta propietaria); si no está, en el navegador. */
fun openInYouTube(context: Context, videoId: String) {
    val app = Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube:$videoId"))
        .setPackage("com.google.android.youtube")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(app)
    } catch (e: ActivityNotFoundException) {
        openUrl(context, "https://www.youtube.com/watch?v=$videoId")
    }
}

fun openUrl(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
    }
}

private fun playLocal(context: Context, path: String) {
    val file = File(path)
    if (!file.exists()) return
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/*")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(Intent.createChooser(intent, "Reproducir copia local").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
    }
}
