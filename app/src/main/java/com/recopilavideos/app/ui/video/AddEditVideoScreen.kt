package com.recopilavideos.app.ui.video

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.recopilavideos.app.data.db.VideoEntity
import com.recopilavideos.app.data.model.Platform
import com.recopilavideos.app.data.model.UploadStatus
import com.recopilavideos.app.ui.common.PlatformBadge
import com.recopilavideos.app.ui.common.SectionTitle
import com.recopilavideos.app.ui.common.ThumbnailPickerFlow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import coil.compose.AsyncImage
import com.recopilavideos.app.domain.VideoSearch
import com.recopilavideos.app.ui.common.VideoThumbnail
import com.recopilavideos.app.ui.common.formatBytes

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddEditVideoScreen(
    vm: AddEditViewModel,
    onBack: () -> Unit,
    onSaved: (Long) -> Unit,
    onOpenExisting: (Long) -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val allTags by vm.allHashtags.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val snackbar = remember { SnackbarHostState() }

    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let(vm::onFilePicked)
    }
    val openDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::onFilePicked)
    }
    var pendingThumbnail by remember { mutableStateOf<android.net.Uri?>(null) }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        pendingThumbnail = uri
    }
    ThumbnailPickerFlow(
        uri = pendingThumbnail, importer = vm.importer,
        onSaved = vm::onThumbnailSaved, onError = vm::showError,
        onFinished = { pendingThumbnail = null }
    )

    LaunchedEffect(state.savedId) { state.savedId?.let(onSaved) }
    LaunchedEffect(state.error) {
        state.error?.let { snackbar.showSnackbar(it); vm.clearError() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (state.editingId == null) "Añadir vídeo" else "Editar vídeo") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Atrás") } },
                actions = {
                    TextButton(onClick = vm::save, enabled = state.canSave) {
                        if (state.saving) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Text("GUARDAR")
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 720.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .imePadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // ---------- Enlace
                SectionTitle("Enlace del vídeo")
                OutlinedTextField(
                    value = state.urlInput,
                    onValueChange = vm::setUrl,
                    label = { Text("URL de YouTube, Instagram, TikTok o X") },
                    isError = state.urlError != null,
                    supportingText = { state.urlError?.let { Text(it) } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { vm.analyze() }),
                    trailingIcon = {
                        IconButton(onClick = {
                            clipboard.getText()?.text?.let { vm.setUrl(it); vm.analyze() }
                        }) { Icon(Icons.Outlined.ContentPaste, "Pegar desde el portapapeles") }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = state.existing?.youtubeVideoId == null || state.existing?.originalUrl == null,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = vm::analyze, enabled = state.urlInput.isNotBlank() && !state.analyzing) {
                        Icon(Icons.Outlined.TravelExplore, null, Modifier.size(18.dp))
                        Text("  Analizar enlace")
                    }
                    if (state.analyzing) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    state.platform?.let { PlatformBadge(it) }
                }

                // ---------- Miniatura
                SectionTitle("Miniatura")
                val preview = VideoEntity(
                    platform = state.platform ?: Platform.WEB, title = state.title, addedAt = 0,
                    uploadStatus = UploadStatus.PENDING_IMPORT, thumbnailUrl = state.thumbnailUrl,
                    localThumbnailPath = state.localThumbnailPath,
                )
                VideoThumbnail(preview, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                state.metadataNote?.let { InfoText(it) }
                OutlinedButton(onClick = {
                    pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) {
                    Icon(Icons.Outlined.Image, null, Modifier.size(18.dp)); Text("  Elegir miniatura de la galería")
                }

                // ---------- Datos
                SectionTitle("Información")
                OutlinedTextField(
                    value = state.title, onValueChange = vm::setTitle, label = { Text("Título") },
                    modifier = Modifier.fillMaxWidth(),
                    supportingText = { Text("${state.title.length}/100 (YouTube admite hasta 100 caracteres)") }
                )
                OutlinedTextField(
                    value = state.notes, onValueChange = vm::setNotes, label = { Text("Notas (solo en la app)") },
                    modifier = Modifier.fillMaxWidth(), minLines = 2
                )

                // ---------- Archivo
                SectionTitle("Vídeo")
                FileSection(state, vm,
                    onGallery = { pickVideo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                    onFiles = { openDocument.launch(arrayOf("video/*")) })

                // ---------- Clasificación
                SectionTitle("Clasificación")
                val selectedCat = categories.firstOrNull { it.category.id == state.categoryId }
                Dropdown(
                    label = "Categoría",
                    selected = selectedCat?.category?.name ?: "Sin categoría",
                    options = listOf<Pair<Long?, String>>(null to "Sin categoría") + categories.map { it.category.id to it.category.name },
                    onSelect = vm::setCategory
                )
                if (selectedCat != null) {
                    Dropdown(
                        label = "Subcategoría",
                        selected = selectedCat.subcategories.firstOrNull { it.id == state.subcategoryId }?.name ?: "Sin subcategoría",
                        options = listOf<Pair<Long?, String>>(null to "Sin subcategoría") + selectedCat.subcategories.map { it.id to it.name },
                        onSelect = vm::setSubcategory
                    )
                }

                SectionTitle("Hashtags")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.hashtags.forEach { tag ->
                        InputChip(selected = true, onClick = { vm.removeHashtag(tag) }, label = { Text("#$tag") },
                            trailingIcon = { Icon(Icons.Outlined.Clear, "Quitar #$tag", Modifier.size(16.dp)) })
                    }
                }
                OutlinedTextField(
                    value = state.hashtagInput, onValueChange = vm::setHashtagInput,
                    label = { Text("Añadir hashtags (separados por espacios)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { vm.addHashtags() }),
                )
                val prefix = state.hashtagInput.removePrefix("#").lowercase()
                val suggestions = allTags.filter { it.name !in state.hashtags && (prefix.isEmpty() || it.name.startsWith(prefix)) }.take(12)
                if (suggestions.isNotEmpty()) {
                    Text("Reutilizar hashtags existentes:", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        suggestions.forEach { s ->
                            AssistChip(onClick = { vm.addHashtags(s.name) }, label = { Text("#${s.name}") })
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Marcar como favorito", Modifier.weight(1f))
                    Switch(checked = state.favorite, onCheckedChange = vm::setFavorite)
                }
                Button(onClick = vm::save, enabled = state.canSave, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                    Text(if (state.editingId == null) "GUARDAR EN LA BIBLIOTECA" else "GUARDAR CAMBIOS")
                }
            }
        }
    }

    if (state.picker.open) ChannelPickerSheet(state.picker, vm)

    state.duplicate?.let { dup ->
        AlertDialog(
            onDismissRequest = vm::dismissDuplicate,
            title = { Text("Este vídeo ya está en tu biblioteca") },
            text = { Text("El enlace ya se guardó como «${dup.title}». Para evitar duplicados, abre la ficha existente.") },
            confirmButton = { TextButton(onClick = { vm.dismissDuplicate(); onOpenExisting(dup.id) }) { Text("Abrir ficha") } },
            dismissButton = { TextButton(onClick = onBack) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun FileSection(state: AddEditUiState, vm: AddEditViewModel, onGallery: () -> Unit, onFiles: () -> Unit) {
    val existing = state.existing
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                existing?.youtubeVideoId != null -> InfoText("Este vídeo ya está alojado en YouTube (ID ${existing.youtubeVideoId}).")
                existing?.tempFilePath != null && state.pickedFile == null ->
                    InfoText("Ya hay un archivo importado (${existing.sourceFileName ?: "vídeo"}). Puedes sustituirlo eligiendo otro.")
                else -> state.acquisition?.let { acq ->
                    InfoText(acq.message)
                    if (acq.downloadable) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Descargar el archivo del enlace" + (acq.contentLength?.let { " (${formatBytes(it)})" } ?: ""),
                                Modifier.weight(1f))
                            Switch(checked = state.downloadDirect && state.pickedFile == null, onCheckedChange = vm::setDownloadDirect,
                                enabled = state.pickedFile == null)
                        }
                    }
                }
            }
            if (state.canAttachFile) {
                state.pickedFile?.let { f ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.VideoFile, null)
                        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                            Text(f.name, style = MaterialTheme.typography.bodyMedium)
                            f.size?.let { Text(formatBytes(it), style = MaterialTheme.typography.labelSmall) }
                        }
                        IconButton(onClick = vm::clearPickedFile) { Icon(Icons.Outlined.Clear, "Quitar archivo") }
                    }
                    InfoText("Se guardará una copia en la app para subirla. El archivo original no se modifica ni se elimina.")
                }
                state.channelVideo?.let { cv ->
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(
                                cv.thumbnailUrl, null, contentScale = ContentScale.Crop,
                                modifier = Modifier.size(72.dp, 44.dp).clip(RoundedCornerShape(8.dp))
                            )
                            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                                Text("Vídeo de tu canal", style = MaterialTheme.typography.labelSmall)
                                Text(cv.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2,
                                    overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = vm::clearChannelVideo) { Icon(Icons.Outlined.Clear, "Quitar vídeo del canal") }
                        }
                    }
                    InfoText("Se vinculará con este vídeo que ya está en YouTube: no se sube nada nuevo y su visibilidad no se modifica.")
                }
                Text("Importar un vídeo propio o autorizado:", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onGallery) { Icon(Icons.Outlined.PhotoLibrary, null, Modifier.size(18.dp)); Text("  Galería") }
                    OutlinedButton(onClick = onFiles) { Icon(Icons.Outlined.FolderOpen, null, Modifier.size(18.dp)); Text("  Archivos") }
                }
                Text("O elegir uno que ya está en YouTube:", style = MaterialTheme.typography.labelLarge)
                FilledTonalButton(onClick = vm::openChannelPicker, enabled = state.youtubeConnected, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.SmartDisplay, null, Modifier.size(18.dp)); Text("  Elegir de mi canal de YouTube")
                }
                if (!state.youtubeConnected) {
                    Text("Conecta tu cuenta de Google en Ajustes para ver los vídeos de tu canal.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Hoja con los vídeos ya subidos al canal de YouTube para vincular uno. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChannelPickerSheet(state: ChannelPickerState, vm: AddEditViewModel) {
    ModalBottomSheet(
        onDismissRequest = vm::closeChannelPicker,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Text("Vídeos de tu canal", style = MaterialTheme.typography.titleLarge)
            Text(
                "Elige un vídeo que ya esté en YouTube para guardarlo en tu biblioteca.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = state.query, onValueChange = vm::setPickerQuery,
                placeholder = { Text("Buscar por título") },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                singleLine = true, shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
            )
        }
        val q = VideoSearch.fold(state.query.trim())
        val visible = if (q.isEmpty()) state.items else state.items.filter { VideoSearch.fold(it.title).contains(q) }
        LazyColumn(
            Modifier.fillMaxWidth().heightIn(min = 200.dp, max = 560.dp),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            state.error?.let { msg ->
                item { Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            }
            if (!state.loading && state.error == null && state.items.isEmpty()) {
                item { Text("No hay vídeos en tu canal.", style = MaterialTheme.typography.bodyMedium) }
            }
            items(visible, key = { it.id }) { cv ->
                val already = cv.id in state.inLibrary
                Surface(
                    onClick = { vm.selectChannelVideo(cv) },
                    enabled = !already,
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(Modifier.padding(8.dp).alpha(if (already) 0.5f else 1f), verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(
                            cv.thumbnailUrl, null, contentScale = ContentScale.Crop,
                            modifier = Modifier.size(112.dp, 63.dp).clip(RoundedCornerShape(12.dp))
                        )
                        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(cv.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(publishedLabel(cv.publishedAt), privacyLabelShort(cv.privacyStatus)).joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (already) Text("Ya está en tu biblioteca", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            if (state.loading) {
                item { Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
            } else if (state.nextPageToken != null) {
                item {
                    TextButton(onClick = vm::loadMoreChannelVideos, modifier = Modifier.fillMaxWidth()) { Text("Cargar más vídeos") }
                }
            }
        }
    }
}

private fun publishedLabel(iso: String?): String? = iso?.let {
    runCatching { com.recopilavideos.app.ui.common.formatDate(java.time.Instant.parse(it).toEpochMilli()) }.getOrNull()
}

private fun privacyLabelShort(p: String?): String? = when (p) {
    "private" -> "Privado"
    "unlisted" -> "Oculto"
    "public" -> "Público"
    else -> null
}

@Composable
private fun InfoText(text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(Icons.Outlined.Info, null, Modifier.size(18.dp).padding(top = 2.dp), tint = MaterialTheme.colorScheme.primary)
        Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 6.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Dropdown(
    label: String,
    selected: String,
    options: List<Pair<Long?, String>>,
    onSelect: (Long?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = selected, onValueChange = {}, readOnly = true, label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable)
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (id, name) ->
                DropdownMenuItem(text = { Text(name) }, onClick = { onSelect(id); expanded = false })
            }
        }
    }
}
