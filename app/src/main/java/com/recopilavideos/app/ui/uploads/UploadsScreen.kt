package com.recopilavideos.app.ui.uploads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.recopilavideos.app.AppContainer
import com.recopilavideos.app.data.db.VideoWithDetails
import com.recopilavideos.app.data.model.UploadStatus
import com.recopilavideos.app.ui.common.EmptyState
import com.recopilavideos.app.ui.common.SectionTitle
import com.recopilavideos.app.ui.common.StatusChip
import com.recopilavideos.app.ui.common.UploadProgress
import com.recopilavideos.app.ui.common.VideoThumbnail
import com.recopilavideos.app.ui.common.formatDateTime
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class UploadsState(
    val active: List<VideoWithDetails> = emptyList(),
    val attention: List<VideoWithDetails> = emptyList(),
    val waiting: List<VideoWithDetails> = emptyList(),
    val done: List<VideoWithDetails> = emptyList(),
)

class UploadsViewModel(private val container: AppContainer) : ViewModel() {
    val state: StateFlow<UploadsState> = container.repository.observeVideos().map { videos ->
        UploadsState(
            active = videos.filter { it.video.uploadStatus.isActive },
            attention = videos.filter { it.video.uploadStatus == UploadStatus.ERROR || it.video.uploadStatus == UploadStatus.REQUIRES_AUTH },
            waiting = videos.filter { it.video.uploadStatus == UploadStatus.PENDING_IMPORT },
            done = videos.filter { it.video.uploadStatus == UploadStatus.UPLOADED }
                .sortedByDescending { it.video.uploadedAt ?: 0 }.take(20),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UploadsState())

    val configured get() = container.connection.current.isConfigured

    fun retry(id: Long) = viewModelScope.launch { container.repository.requestUpload(id) }
    fun pause(id: Long) = viewModelScope.launch { container.repository.cancelUpload(id) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UploadsScreen(vm: UploadsViewModel, onBack: () -> Unit, onOpenVideo: (Long) -> Unit, onOpenSettings: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Subidas a YouTube") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Atrás") } }
            )
        }
    ) { padding ->
        if (s.active.isEmpty() && s.attention.isEmpty() && s.done.isEmpty() && s.waiting.isEmpty()) {
            EmptyState(Icons.Outlined.CloudDone, "No hay subidas", "Cuando importes un vídeo, su subida aparecerá aquí.",
                Modifier.padding(padding))
            return@Scaffold
        }
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            section("En curso", s.active) { UploadRow(it, vm, onOpenVideo, onOpenSettings) }
            section("Requieren atención", s.attention) { UploadRow(it, vm, onOpenVideo, onOpenSettings) }
            section("Pendientes de importación (sin archivo)", s.waiting) { UploadRow(it, vm, onOpenVideo, onOpenSettings) }
            section("Subidos correctamente", s.done) { UploadRow(it, vm, onOpenVideo, onOpenSettings) }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.section(
    title: String,
    items: List<VideoWithDetails>,
    row: @Composable (VideoWithDetails) -> Unit,
) {
    if (items.isEmpty()) return
    item(key = "h-$title") { SectionTitle("$title (${items.size})") }
    items(items, key = { "$title-${it.video.id}" }) { row(it) }
}

@Composable
private fun UploadRow(item: VideoWithDetails, vm: UploadsViewModel, onOpenVideo: (Long) -> Unit, onOpenSettings: () -> Unit) {
    val v = item.video
    Card(onClick = { onOpenVideo(v.id) }, shape = MaterialTheme.shapes.large, border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            VideoThumbnail(v, Modifier.width(110.dp).aspectRatio(16f / 10f), cornerRadius = 8)
            Column(Modifier.weight(1f).padding(start = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(v.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                StatusChip(v.uploadStatus)
                UploadProgress(v, Modifier.fillMaxWidth())
                v.lastError?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall,
                        color = if (v.uploadStatus == UploadStatus.ERROR || v.uploadStatus == UploadStatus.REQUIRES_AUTH)
                            MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                v.uploadedAt?.takeIf { v.uploadStatus == UploadStatus.UPLOADED }?.let {
                    Text("Subido el ${formatDateTime(it)}", style = MaterialTheme.typography.labelSmall)
                }
                Row {
                    when (v.uploadStatus) {
                        UploadStatus.UPLOADING, UploadStatus.PENDING_UPLOAD ->
                            if (v.uploadStatus == UploadStatus.UPLOADING) TextButton(onClick = { vm.pause(v.id) }) { Text("Pausar") }
                            else TextButton(onClick = { vm.retry(v.id) }, enabled = vm.configured) { Text("Subir ahora") }
                        UploadStatus.ERROR -> TextButton(onClick = { vm.retry(v.id) }) { Text("Reintentar") }
                        UploadStatus.REQUIRES_AUTH -> TextButton(onClick = onOpenSettings) { Text("Autorizar") }
                        UploadStatus.PROCESSING -> TextButton(onClick = { vm.retry(v.id) }) { Text("Comprobar ahora") }
                        else -> Unit
                    }
                }
            }
        }
    }
}
