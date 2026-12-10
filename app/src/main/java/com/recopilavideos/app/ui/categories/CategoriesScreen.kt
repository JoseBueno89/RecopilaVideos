package com.recopilavideos.app.ui.categories

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material.icons.outlined.YoutubeSearchedFor
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.recopilavideos.app.data.db.CategoryEntity
import com.recopilavideos.app.data.db.CategoryWithSubcategories
import com.recopilavideos.app.data.db.HashtagWithCount
import com.recopilavideos.app.data.db.SubcategoryEntity
import com.recopilavideos.app.ui.common.ConfirmDialog
import com.recopilavideos.app.ui.common.EmptyState
import com.recopilavideos.app.ui.common.TextFieldDialog

private sealed interface CatDialog {
    data object NewCategory : CatDialog
    data class RenameCategory(val c: CategoryEntity) : CatDialog
    data class DeleteCategory(val c: CategoryEntity, val count: Int) : CatDialog
    data class YoutubeCategory(val c: CategoryEntity) : CatDialog
    data class NewSub(val categoryId: Long) : CatDialog
    data class RenameSub(val s: SubcategoryEntity) : CatDialog
    data class DeleteSub(val s: SubcategoryEntity, val count: Int) : CatDialog
    data object NewHashtag : CatDialog
    data class RenameHashtag(val h: HashtagWithCount) : CatDialog
    data class DeleteHashtag(val h: HashtagWithCount) : CatDialog
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoriesScreen(
    vm: CategoriesViewModel,
    onOpenCategory: (Long) -> Unit,
    onOpenHashtag: (String) -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var dialog by remember { mutableStateOf<CatDialog?>(null) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Categorías") }) },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { dialog = if (tab == 0) CatDialog.NewCategory else CatDialog.NewHashtag },
                icon = { Icon(Icons.Outlined.Add, null) },
                text = { Text(if (tab == 0) "Nueva categoría" else "Nuevo hashtag") }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            PrimaryTabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Categorías") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Hashtags") })
            }
            if (tab == 0) {
                LazyColumn(contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(state.categories, key = { it.category.id }) { c ->
                        CategoryCard(
                            c, state.videoCountByCategory[c.category.id] ?: 0, state.videoCountBySub,
                            onOpen = { onOpenCategory(c.category.id) },
                            onDialog = { dialog = it },
                        )
                    }
                }
            } else {
                if (state.hashtags.isEmpty()) {
                    EmptyState(Icons.Outlined.Tag, "Sin hashtags", "Crea hashtags aquí o añádelos al guardar un vídeo.")
                }
                LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                    items(state.hashtags, key = { it.id }) { h ->
                        ListItem(
                            headlineContent = { Text("#${h.name}") },
                            supportingContent = { Text(if (h.count == 1) "1 vídeo" else "${h.count} vídeos") },
                            trailingContent = {
                                Row {
                                    IconButton(onClick = { dialog = CatDialog.RenameHashtag(h) }) { Icon(Icons.Outlined.Edit, "Editar") }
                                    IconButton(onClick = { dialog = CatDialog.DeleteHashtag(h) }) { Icon(Icons.Outlined.Delete, "Eliminar") }
                                }
                            },
                            modifier = Modifier.clickable { onOpenHashtag(h.name) }
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    when (val d = dialog) {
        null -> Unit
        CatDialog.NewCategory -> TextFieldDialog("Nueva categoría", "Nombre", onConfirm = vm::addCategory, onDismiss = { dialog = null })
        is CatDialog.RenameCategory -> TextFieldDialog("Renombrar categoría", "Nombre", d.c.name,
            onConfirm = { vm.renameCategory(d.c, it) }, onDismiss = { dialog = null })
        is CatDialog.DeleteCategory -> ConfirmDialog(
            "¿Eliminar «${d.c.name}»?",
            "Se eliminarán también sus subcategorías. ${if (d.count > 0) "Los ${d.count} vídeos asociados se conservarán sin categoría." else ""}",
            "Eliminar", { vm.deleteCategory(d.c) }, { dialog = null }, destructive = true
        )
        is CatDialog.YoutubeCategory -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Categoría de YouTube para «${d.c.name}»") },
            text = {
                Column {
                    YOUTUBE_CATEGORIES.forEach { (id, label) ->
                        Row(Modifier.fillMaxWidth().clickable { vm.setYoutubeCategory(d.c, id); dialog = null }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = d.c.youtubeCategoryId == id, onClick = null)
                            Text(label, Modifier.padding(start = 8.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text("Cerrar") } }
        )
        is CatDialog.NewSub -> TextFieldDialog("Nueva subcategoría", "Nombre",
            onConfirm = { vm.addSubcategory(d.categoryId, it) }, onDismiss = { dialog = null })
        is CatDialog.RenameSub -> TextFieldDialog("Renombrar subcategoría", "Nombre", d.s.name,
            onConfirm = { vm.renameSubcategory(d.s, it) }, onDismiss = { dialog = null })
        is CatDialog.DeleteSub -> ConfirmDialog(
            "¿Eliminar «${d.s.name}»?",
            if (d.count > 0) "Los ${d.count} vídeos asociados se conservarán sin subcategoría." else "La subcategoría no tiene vídeos.",
            "Eliminar", { vm.deleteSubcategory(d.s) }, { dialog = null }, destructive = true
        )
        CatDialog.NewHashtag -> TextFieldDialog("Nuevo hashtag", "Hashtag (sin espacios)",
            onConfirm = vm::createHashtag, onDismiss = { dialog = null })
        is CatDialog.RenameHashtag -> TextFieldDialog("Editar hashtag", "Hashtag", d.h.name,
            onConfirm = { vm.renameHashtag(d.h.id, it) }, onDismiss = { dialog = null })
        is CatDialog.DeleteHashtag -> ConfirmDialog(
            "¿Eliminar #${d.h.name}?",
            "Se quitará de ${d.h.count} vídeo(s). Los vídeos no se eliminan.",
            "Eliminar", { vm.deleteHashtag(d.h) }, { dialog = null }, destructive = true
        )
    }
}

@Composable
private fun CategoryCard(
    c: CategoryWithSubcategories,
    count: Int,
    subCounts: Map<Long, Int>,
    onOpen: () -> Unit,
    onDialog: (CatDialog) -> Unit,
) {
    var expanded by rememberSaveable(c.category.id) { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    Card(shape = MaterialTheme.shapes.large, border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(c.category.name, style = MaterialTheme.typography.titleMedium)
                Text("${if (count == 1) "1 vídeo" else "$count vídeos"} · ${c.subcategories.size} subcategorías", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { expanded = !expanded }) {
                Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    if (expanded) "Ocultar subcategorías" else "Ver subcategorías")
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "Opciones") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Renombrar") }, leadingIcon = { Icon(Icons.Outlined.Edit, null) },
                        onClick = { menu = false; onDialog(CatDialog.RenameCategory(c.category)) })
                    DropdownMenuItem(text = { Text("Añadir subcategoría") }, leadingIcon = { Icon(Icons.Outlined.Add, null) },
                        onClick = { menu = false; onDialog(CatDialog.NewSub(c.category.id)) })
                    DropdownMenuItem(text = { Text("Categoría de YouTube") }, leadingIcon = { Icon(Icons.Outlined.YoutubeSearchedFor, null) },
                        onClick = { menu = false; onDialog(CatDialog.YoutubeCategory(c.category)) })
                    DropdownMenuItem(text = { Text("Eliminar") }, leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                        onClick = { menu = false; onDialog(CatDialog.DeleteCategory(c.category, count)) })
                }
            }
        }
        AnimatedVisibility(expanded) {
            Column(Modifier.padding(bottom = 8.dp)) {
                c.subcategories.sortedBy { it.position }.forEach { s ->
                    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${s.name} (${subCounts[s.id] ?: 0})", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        IconButton(onClick = { onDialog(CatDialog.RenameSub(s)) }) { Icon(Icons.Outlined.Edit, "Renombrar ${s.name}") }
                        IconButton(onClick = { onDialog(CatDialog.DeleteSub(s, subCounts[s.id] ?: 0)) }) {
                            Icon(Icons.Outlined.Delete, "Eliminar ${s.name}")
                        }
                    }
                }
                TextButton(onClick = { onDialog(CatDialog.NewSub(c.category.id)) }, modifier = Modifier.padding(start = 16.dp)) {
                    Icon(Icons.Outlined.Add, null); Text(" Añadir subcategoría")
                }
            }
        }
    }
}
