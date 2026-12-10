package com.recopilavideos.app.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.recopilavideos.app.data.model.Platform
import com.recopilavideos.app.data.model.SortOrder
import com.recopilavideos.app.data.model.UploadStatus
import com.recopilavideos.app.ui.common.EmptyState
import com.recopilavideos.app.ui.common.SectionTitle
import com.recopilavideos.app.ui.common.VideoGridCard
import com.recopilavideos.app.ui.common.VideoListRow

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LibraryScreen(
    vm: LibraryViewModel,
    title: String,
    favoritesMode: Boolean,
    onOpenVideo: (Long) -> Unit,
    onAddVideo: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var showSort by remember { mutableStateOf(false) }
    val f = state.filter

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                actions = {
                    BadgedBox(badge = { if (f.activeCount > (if (favoritesMode) 1 else 0)) Badge { Text("${f.activeCount}") } }) {
                        IconButton(onClick = { showFilters = true }) { Icon(Icons.Outlined.FilterList, "Filtros") }
                    }
                    Box {
                        IconButton(onClick = { showSort = true }) { Icon(Icons.AutoMirrored.Outlined.Sort, "Ordenar") }
                        DropdownMenu(expanded = showSort, onDismissRequest = { showSort = false }) {
                            SortOrder.entries.forEach { o ->
                                DropdownMenuItem(
                                    text = { Text(o.label) },
                                    leadingIcon = { RadioButton(selected = f.sort == o, onClick = null) },
                                    onClick = { vm.setSort(o); showSort = false }
                                )
                            }
                        }
                    }
                    IconButton(onClick = { vm.setGrid(!state.gridView) }) {
                        Icon(
                            if (state.gridView) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView,
                            if (state.gridView) "Vista de lista" else "Vista de cuadrícula"
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = f.query,
                onValueChange = vm::setQuery,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                placeholder = { Text("Buscar por título, categoría, #hashtag…") },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                trailingIcon = {
                    if (f.query.isNotEmpty()) IconButton(onClick = { vm.setQuery("") }) { Icon(Icons.Outlined.Clear, "Borrar búsqueda") }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.extraLarge,
            )
            ActiveFilters(state, vm, favoritesMode)
            Text(
                "${state.videos.size} de ${state.totalCount} vídeos",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
            when {
                state.loading -> Unit
                state.totalCount == 0 -> EmptyState(
                    if (favoritesMode) Icons.Outlined.FavoriteBorder else Icons.Outlined.VideoLibrary,
                    if (favoritesMode) "Aún no tienes favoritos" else "Tu biblioteca está vacía",
                    if (favoritesMode) "Pulsa el corazón de cualquier vídeo para añadirlo aquí."
                    else "Comparte un vídeo desde YouTube, Instagram, TikTok o X, o añade uno manualmente.",
                    action = if (!favoritesMode) ({ Button(onClick = onAddVideo) { Text("Añadir vídeo") } }) else null
                )
                state.videos.isEmpty() -> EmptyState(
                    Icons.Outlined.SearchOff, "Sin resultados",
                    "Ningún vídeo coincide con la búsqueda y los filtros.",
                    action = { TextButton(onClick = { vm.clearFilters(); vm.setQuery("") }) { Text("Limpiar filtros") } }
                )
                else -> LazyVerticalGrid(
                    columns = if (state.gridView) GridCells.Adaptive(170.dp) else GridCells.Adaptive(420.dp),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(state.videos, key = { it.video.id }) { item ->
                        if (state.gridView) {
                            VideoGridCard(item, { onOpenVideo(item.video.id) }, { vm.toggleFavorite(item) },
                                Modifier.animateItem())
                        } else {
                            VideoListRow(item, { onOpenVideo(item.video.id) }, { vm.toggleFavorite(item) },
                                Modifier.animateItem())
                        }
                    }
                }
            }
        }
    }

    if (showFilters) {
        ModalBottomSheet(
            onDismissRequest = { showFilters = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            FilterSheet(state, vm, favoritesMode)
        }
    }
}

@Composable
private fun ActiveFilters(state: LibraryUiState, vm: LibraryViewModel, favoritesMode: Boolean) {
    val f = state.filter
    val chips = buildList<Pair<String, () -> Unit>> {
        if (f.favoritesOnly && !favoritesMode) add("Favoritos" to { vm.setFavoritesOnly(false) })
        f.categoryId?.let { id ->
            state.categories.firstOrNull { it.category.id == id }?.let { add(it.category.name to { vm.setCategory(null) }) }
        }
        f.subcategoryId?.let { id ->
            state.categories.flatMap { it.subcategories }.firstOrNull { it.id == id }
                ?.let { add(it.name to { vm.setSubcategory(null) }) }
        }
        f.platforms.forEach { p -> add(p.label to { vm.togglePlatform(p) }) }
        f.statuses.forEach { s -> add(s.label to { vm.toggleStatus(s) }) }
        f.hashtags.forEach { h -> add("#$h" to { vm.toggleHashtag(h) }) }
    }
    if (chips.isEmpty()) return
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(chips.size) { i ->
            val (label, remove) = chips[i]
            InputChip(
                selected = true, onClick = remove, label = { Text(label) },
                trailingIcon = { Icon(Icons.Outlined.Clear, "Quitar filtro") }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterSheet(state: LibraryUiState, vm: LibraryViewModel, favoritesMode: Boolean) {
    val f = state.filter
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Filtros", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            TextButton(onClick = vm::clearFilters) { Text("Limpiar") }
        }
        if (!favoritesMode) {
            FilterChip(selected = f.favoritesOnly, onClick = { vm.setFavoritesOnly(!f.favoritesOnly) },
                label = { Text("Solo favoritos") })
        }
        SectionTitle("Categoría")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            state.categories.forEach { c ->
                FilterChip(
                    selected = f.categoryId == c.category.id,
                    onClick = { vm.setCategory(if (f.categoryId == c.category.id) null else c.category.id) },
                    label = { Text(c.category.name) }
                )
            }
        }
        val subs = state.categories.firstOrNull { it.category.id == f.categoryId }?.subcategories.orEmpty()
        if (subs.isNotEmpty()) {
            SectionTitle("Subcategoría")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                subs.forEach { s ->
                    FilterChip(
                        selected = f.subcategoryId == s.id,
                        onClick = { vm.setSubcategory(if (f.subcategoryId == s.id) null else s.id) },
                        label = { Text(s.name) }
                    )
                }
            }
        }
        SectionTitle("Plataforma")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Platform.entries.forEach { p ->
                FilterChip(selected = p in f.platforms, onClick = { vm.togglePlatform(p) }, label = { Text(p.label) })
            }
        }
        SectionTitle("Estado de subida")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            UploadStatus.entries.forEach { s ->
                FilterChip(selected = s in f.statuses, onClick = { vm.toggleStatus(s) }, label = { Text(s.label) })
            }
        }
        SectionTitle("Hashtags (se combinan: deben estar todos)")
        if (state.hashtags.isEmpty()) {
            Text("Todavía no hay hashtags.", style = MaterialTheme.typography.bodySmall)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            state.hashtags.forEach { h ->
                FilterChip(
                    selected = h.name in f.hashtags, onClick = { vm.toggleHashtag(h.name) },
                    label = { Text("#${h.name} (${h.count})") }
                )
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}
