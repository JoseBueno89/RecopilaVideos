package com.recopilavideos.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.recopilavideos.app.AppContainer
import com.recopilavideos.app.data.db.VideoWithDetails
import com.recopilavideos.app.data.model.UploadStatus
import com.recopilavideos.app.data.prefs.GoogleConnection
import com.recopilavideos.app.ui.common.AppCard
import com.recopilavideos.app.ui.common.SectionTitle
import com.recopilavideos.app.ui.common.VideoGridCard
import com.recopilavideos.app.ui.common.VideoListRow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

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

private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 6..13 -> "Buenos días"
    in 14..20 -> "Buenas tardes"
    else -> "Buenas noches"
}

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
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAddVideo,
                icon = { Icon(Icons.Outlined.Add, null) },
                text = { Text("Nuevo vídeo") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 900.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp).padding(top = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Cabecera
                Column {
                    Text(greeting().uppercase(), style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary)
                    Text("Tu videoteca", style = MaterialTheme.typography.headlineLarge)
                }
                SearchPill(onSearch)
                ConnectionCard(s.connection, onConnect, onOpenSettings)
                StatsPanel(s)

                if (s.attention > 0) {
                    AppCard(onClick = onOpenUploads, color = MaterialTheme.colorScheme.errorContainer) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.ErrorOutline, null, tint = MaterialTheme.colorScheme.onErrorContainer)
                            Text(
                                "${s.attention} vídeo(s) necesitan tu atención",
                                Modifier.weight(1f).padding(horizontal = 12.dp),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onErrorContainer)
                        }
                    }
                }

                if (s.active.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionTitle("En curso", Modifier.weight(1f), topPadding = 8.dp)
                        TextButton(onClick = onOpenUploads) { Text("Ver subidas") }
                    }
                    s.active.take(3).forEach { item ->
                        VideoListRow(item, { onOpenVideo(item.video.id) }, { vm.toggleFavorite(item) })
                    }
                }

                if (s.recent.isNotEmpty()) {
                    SectionTitle("Añadidos recientemente", topPadding = 8.dp)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(end = 8.dp)) {
                        items(s.recent, key = { it.video.id }) { item ->
                            VideoGridCard(item, { onOpenVideo(item.video.id) }, { vm.toggleFavorite(item) }, Modifier.width(230.dp))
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
private fun SearchPill(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().height(54.dp)
    ) {
        Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                "Buscar vídeos, categorías o #hashtags",
                Modifier.padding(start = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ConnectionCard(conn: GoogleConnection, onConnect: () -> Unit, onOpenSettings: () -> Unit) {
    if (!conn.isConfigured) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Outlined.Lock, null)
                Text("Conecta tu canal de YouTube", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Tus vídeos se guardarán como privados en tu canal. Solo tú podrás verlos.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Button(
                    onClick = onConnect,
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.onPrimary,
                        contentColor = MaterialTheme.colorScheme.primary
                    )
                ) { Text("Conectar con Google") }
            }
        }
        return
    }
    AppCard(onClick = onOpenSettings, highlighted = conn.needsReauth) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(conn.channelThumbnailUrl, "Imagen del canal", Modifier.size(46.dp).clip(CircleShape))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(conn.channelTitle ?: "Canal", style = MaterialTheme.typography.titleMedium, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                Text(
                    if (conn.needsReauth) "Requiere volver a autorizar" else "Subidas privadas activas",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (conn.needsReauth) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                if (conn.needsReauth) Icons.Outlined.Key else Icons.AutoMirrored.Outlined.KeyboardArrowRight, null,
                tint = if (conn.needsReauth) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StatsPanel(s: HomeState) {
    AppCard {
        Row(Modifier.padding(vertical = 16.dp)) {
            Stat("Vídeos", s.total, Modifier.weight(1f))
            Stat("En YouTube", s.onYouTube, Modifier.weight(1f))
            Stat("Sin subir", s.pending, Modifier.weight(1f))
            Stat("Favoritos", s.favorites, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Stat(label: String, value: Int, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$value", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun HowToCard() {
    AppCard(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Cómo empezar", style = MaterialTheme.typography.titleMedium)
            Step(Icons.Outlined.Share, "Comparte", "Desde YouTube, Instagram, TikTok o X pulsa «Compartir» y elige RecopilaVideos.")
            Step(Icons.Outlined.VideoLibrary, "Importa", "Añade el archivo del vídeo (propio o autorizado).")
            Step(Icons.Outlined.CloudUpload, "Se guarda en privado", "Se sube a tu canal de YouTube como privado.")
        }
    }
}

@Composable
private fun Step(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(36.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
