package com.recopilavideos.app.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import com.recopilavideos.app.ui.common.ConfirmDialog
import com.recopilavideos.app.ui.common.SectionTitle
import com.recopilavideos.app.ui.common.formatBytes
import com.recopilavideos.app.ui.common.formatDateTime
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BackupScreen(vm: BackupViewModel, onBack: () -> Unit) {
    val backups by vm.backups.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    var restoreTarget by remember { mutableStateOf<File?>(null) }
    var deleteTarget by remember { mutableStateOf<File?>(null) }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let(vm::export)
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::import)
    }
    val pendingCount by vm.pendingLinksCount.collectAsStateWithLifecycle()
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let(vm::exportPendingLinks)
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Copias de seguridad") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Atrás") } })
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Text(
                        "Las copias incluyen vídeos, enlaces originales, enlaces e identificadores de YouTube, categorías, " +
                            "hashtags y favoritos. No incluyen tokens OAuth, cuentas ni credenciales, ni los archivos de vídeo. " +
                            "Al importar se evitan duplicados usando la URL original y el ID de YouTube.",
                        Modifier.padding(14.dp), style = MaterialTheme.typography.bodySmall
                    )
                }
                SectionTitle("Archivo JSON")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                        exportLauncher.launch("recopilavideos-$stamp.json")
                    }, enabled = !busy) { Text("Exportar biblioteca") }
                    FilledTonalButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }, enabled = !busy) {
                        Text("Importar biblioteca")
                    }
                }
                SectionTitle("Enlaces sin vídeo")
                Text(
                    if (pendingCount == 1) "1 vídeo solo tiene el enlace guardado: no tiene archivo ni está en YouTube."
                    else "$pendingCount vídeos solo tienen el enlace guardado: no tienen archivo ni están en YouTube.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    "Exporta la lista en CSV (se abre con Excel) para descargarlos en el PC, por ejemplo con DescargaVideos, " +
                        "y después impórtalos en cada ficha.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(onClick = {
                    val stamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
                    csvLauncher.launch("enlaces-sin-video-$stamp.csv")
                }, enabled = !busy && pendingCount > 0) { Text("Exportar enlaces sin vídeo (CSV)") }

                SectionTitle("Copias guardadas en el teléfono")
                OutlinedButton(onClick = vm::createBackup, enabled = !busy) { Text("Crear copia de seguridad ahora") }
                if (backups.isEmpty()) Text("No hay copias guardadas.", style = MaterialTheme.typography.bodyMedium)
                backups.forEach { f ->
                    ListItem(
                        headlineContent = { Text(f.name) },
                        supportingContent = { Text("${formatDateTime(f.lastModified())} · ${formatBytes(f.length())}") },
                        trailingContent = {
                            Row {
                                IconButton(onClick = { restoreTarget = f }) { Icon(Icons.Outlined.Restore, "Recuperar") }
                                IconButton(onClick = {
                                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", f)
                                    val send = Intent(Intent.ACTION_SEND).setType("application/json")
                                        .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    try { context.startActivity(Intent.createChooser(send, "Guardar copia en…")) } catch (_: ActivityNotFoundException) {}
                                }) { Icon(Icons.Outlined.Share, "Compartir o guardar en otro sitio") }
                                IconButton(onClick = { deleteTarget = f }) { Icon(Icons.Outlined.Delete, "Eliminar") }
                            }
                        }
                    )
                    HorizontalDivider()
                }
                Text(
                    "Las copias internas se borran si desinstalas la app: guarda una copia fuera del teléfono (Exportar o Compartir).",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
    restoreTarget?.let { f ->
        ConfirmDialog("¿Recuperar esta copia?", "Se combinará con tu biblioteca actual sin crear duplicados.", "Recuperar",
            { vm.restore(f) }, { restoreTarget = null })
    }
    deleteTarget?.let { f ->
        ConfirmDialog("¿Eliminar la copia?", f.name, "Eliminar", { vm.delete(f) }, { deleteTarget = null }, destructive = true)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageScreen(vm: StorageViewModel, onBack: () -> Unit) {
    val s by vm.summary.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var confirmClean by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Almacenamiento") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Atrás") } })
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val sum = s
                if (sum == null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    return@Column
                }
                SectionTitle("Espacio ocupado por RecopilaVideos")
                Row2("Copias temporales de vídeos", "${formatBytes(sum.tempVideosBytes)} (${sum.tempVideosCount} archivos)")
                Row2("Miniaturas locales", formatBytes(sum.thumbnailsBytes))
                Row2("Copias de seguridad internas", formatBytes(sum.backupsBytes))
                Row2("Base de datos", formatBytes(sum.databaseBytes))
                Row2("Espacio libre en el teléfono", formatBytes(sum.freeBytes))
                SectionTitle("Limpieza")
                Text(
                    "Solo se eliminan copias internas de la app. Los archivos originales de tu teléfono nunca se borran.",
                    style = MaterialTheme.typography.bodySmall
                )
                Button(onClick = { confirmClean = true }, enabled = sum.removableCount > 0) {
                    Text("Eliminar copias ya confirmadas en YouTube (${sum.removableCount} · ${formatBytes(sum.removableBytes)})")
                }
                OutlinedButton(onClick = vm::cleanOrphans) { Text("Eliminar archivos internos huérfanos") }
            }
        }
    }
    if (confirmClean) {
        ConfirmDialog(
            "¿Liberar espacio?",
            "Se eliminarán las copias temporales de los vídeos que YouTube ya ha confirmado como subidos y procesados. Seguirán disponibles en tu canal privado.",
            "Eliminar", vm::cleanConfirmed, { confirmClean = false }
        )
    }
}

@Composable
private fun Row2(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
    }
}
