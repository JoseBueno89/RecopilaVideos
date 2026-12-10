package com.recopilavideos.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddLink
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.recopilavideos.app.AppContainer
import com.recopilavideos.app.data.db.VideoWithDetails
import com.recopilavideos.app.data.model.UploadStatus
import com.recopilavideos.app.data.prefs.GoogleConnection
import com.recopilavideos.app.ui.common.SectionTitle
import com.recopilavideos.app.ui.common.VideoGridCard
import com.recopilavideos.app.ui.common.VideoListRow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HomeState(
    val total: Int = 0,
    val onYouTube: Int = 0,
    val pending: Int = 0,
    val favorites: Int = 0,
    val recent: List<VideoWithDetails> = emptyList(),
    val active: List<VideoWithDetails> = emptyList(),
    val attention: Int = 0,
    val connection: GoogleConnection = GoogleConnection(),
)

class HomeViewModel(private val container: AppContainer) : ViewModel() {
    val state: StateFlow<HomeState> = combine(
        container.repository.observeVideos(), container.connection.state
    ) { videos, conn ->
        HomeState(
            total = videos.size,
            onYouTube = videos.count { it.video.youtubeVideoId != null },
            pending = videos.count { it.video.youtubeVideoId == null },
            favorites = videos.count { it.video.favorite },
            recent = videos.sortedByDescending { it.video.addedAt }.take(10),
            active = videos.filter { it.video.uploadStatus.isActive },
            attention = videos.count { it.video.uploadStatus == UploadStatus.ERROR || it.video.uploadStatus == UploadStatus.REQUIRES_AUTH },
            connection = conn,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeState())

    fun toggleFavorite(item: VideoWithDetails) {
        viewModelScope.launch { container.repository.setFavorite(item.video.id, !item.video.favorite) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    vm: HomeViewModel,
    onAddVideo: () -> Unit,
    onSearch: () -> Unit,
    onOpenVideo: (Long) -> Unit,
    onOpenUploads: () -> Unit,
    onConnect: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val s by vm.state.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("RecopilaVideos") },
                actions = { IconButton(onClick = onSearch) { Icon(Icons.Outlined.Search, "Buscar") } }
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 900.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ConnectionCard(s.connection, onConnect, onOpenSettings)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Stat("Vídeos", s.total, Modifier.weight(1f))
                    Stat("En YouTube", s.onYouTube, Modifier.weight(1f))
                    Stat("Sin subir", s.pending, Modifier.weight(1f))
                    Stat("Favoritos", s.favorites, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = onAddVideo, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.AddLink, null, Modifier.size(18.dp)); Text("  Añadir vídeo")
                    }
                    FilledTonalButton(onClick = onOpenUploads, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.CloudUpload, null, Modifier.size(18.dp)); Text("  Subidas")
                    }
                }
                if (s.attention > 0) {
                    Card(onClick = onOpenUploads, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                        Text("${s.attention} vídeo(s) necesitan tu atención (error o autorización). Toca para revisarlos.",
                            Modifier.padding(14.dp))
                    }
                }
                if (s.active.isNotEmpty()) {
                    SectionTitle("En curso")
                    s.active.take(3).forEach { item ->
                        VideoListRow(item, { onOpenVideo(item.video.id) }, { vm.toggleFavorite(item) })
                    }
                    if (s.active.size > 3) TextButton(onClick = onOpenUploads) { Text("Ver todas las subidas") }
                }
                if (s.recent.isNotEmpty()) {
                    SectionTitle("Añadidos recientemente")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(end = 16.dp)) {
                        items(s.recent, key = { it.video.id }) { item ->
                            VideoGridCard(item, { onOpenVideo(item.video.id) }, { vm.toggleFavorite(item) }, Modifier.width(220.dp))
                        }
                    }
                } else {
                    HowToCard()
                }
            }
        }
    }
}

@Composable
private fun ConnectionCard(conn: GoogleConnection, onConnect: () -> Unit, onOpenSettings: () -> Unit) {
    if (!conn.isConfigured) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Conecta tu canal de YouTube", style = MaterialTheme.typography.titleMedium)
                Text("Conecta tu cuenta de Google para almacenar tus vídeos en tu canal privado de YouTube.")
                Button(onClick = onConnect) { Text("CONECTAR CON GOOGLE") }
            }
        }
        return
    }
    Card(onClick = onOpenSettings, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(conn.channelThumbnailUrl, "Imagen del canal", Modifier.size(44.dp).clip(CircleShape))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(conn.channelTitle ?: "Canal", style = MaterialTheme.typography.titleSmall)
                Text(
                    if (conn.needsReauth) "Requiere volver a autorizar" else "Subidas privadas · ${conn.accountEmail ?: ""}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (conn.needsReauth) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (conn.needsReauth) Icon(Icons.Outlined.Key, null, tint = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun Stat(label: String, value: Int, modifier: Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(vertical = 12.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$value", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}

@Composable
private fun HowToCard() {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.VideoLibrary, null, tint = MaterialTheme.colorScheme.primary)
                Text("  Cómo empezar", style = MaterialTheme.typography.titleMedium)
            }
            Row(verticalAlignment = Alignment.Top) {
                Icon(Icons.Outlined.Share, null, Modifier.size(18.dp))
                Text("  En YouTube, Instagram, TikTok o X pulsa «Compartir» y elige RecopilaVideos.",
                    style = MaterialTheme.typography.bodyMedium)
            }
            Text("• También puedes pegar un enlace con «Añadir vídeo».", style = MaterialTheme.typography.bodyMedium)
            Text("• Importa el archivo del vídeo (propio o autorizado) y se subirá como privado a tu canal.",
                style = MaterialTheme.typography.bodyMedium)
            Text("• Clasifícalo con categorías y hashtags y márcalo como favorito.", style = MaterialTheme.typography.bodyMedium)
        }
    }
}
