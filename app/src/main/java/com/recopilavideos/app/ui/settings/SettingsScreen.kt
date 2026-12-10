package com.recopilavideos.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.SystemUpdate
import com.recopilavideos.app.update.UpdateConfig
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.recopilavideos.app.data.prefs.ThemeMode
import com.recopilavideos.app.ui.common.ConfirmDialog
import com.recopilavideos.app.ui.common.SectionTitle
import com.recopilavideos.app.ui.common.formatDateTime
import com.recopilavideos.app.ui.video.openUrl
import com.recopilavideos.app.youtube.GoogleAuthManager


@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    vm: SettingsViewModel,
    onConnect: () -> Unit,
    onReauthorize: () -> Unit,
    onChangeChannel: () -> Unit,
    onOpenUploads: () -> Unit,
    onOpenBackups: () -> Unit,
    onOpenStorage: () -> Unit,
    onCheckUpdates: () -> Unit,
) {
    val updateState by vm.updates.collectAsStateWithLifecycle()
    val conn by vm.connection.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    var confirmDisconnect by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    Scaffold(topBar = { TopAppBar(title = { Text("Ajustes") }) }, snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())

                SectionTitle("Cuenta de Google y canal de YouTube")
                if (!conn.isConfigured) {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("No hay ninguna cuenta conectada.", style = MaterialTheme.typography.titleSmall)
                            Text("Conecta tu cuenta para subir los vídeos a tu canal privado de YouTube.")
                            Button(onClick = onConnect) { Text("CONECTAR CON GOOGLE") }
                        }
                    }
                } else {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AsyncImage(conn.channelThumbnailUrl, "Imagen del canal", Modifier.size(52.dp).clip(CircleShape))
                                Column(Modifier.padding(start = 12.dp)) {
                                    Text(conn.channelTitle ?: "Canal", style = MaterialTheme.typography.titleMedium)
                                    Text("ID: ${conn.channelId}", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            HorizontalDivider()
                            Labeled("Cuenta conectada", conn.accountEmail ?: "(no disponible)")
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val ok = conn.lastCheckOk == true && !conn.needsReauth
                                Icon(if (ok) Icons.Outlined.CheckCircle else if (conn.needsReauth) Icons.Outlined.Key else Icons.Outlined.ErrorOutline,
                                    null, tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                                Column(Modifier.padding(start = 8.dp)) {
                                    Text(
                                        when {
                                            conn.needsReauth -> "Requiere volver a autorizar"
                                            conn.lastCheckOk == true -> "Conectado"
                                            conn.lastCheckOk == false -> "Problema de conexión"
                                            else -> "Sin comprobar"
                                        }, style = MaterialTheme.typography.bodyMedium
                                    )
                                    conn.lastCheckAt?.let {
                                        Text("Última comprobación: ${formatDateTime(it)}${conn.lastCheckMessage?.let { m -> " · $m" } ?: ""}",
                                            style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                            Text("Permisos concedidos:", style = MaterialTheme.typography.labelLarge)
                            conn.grantedScopes.forEach { Text("• " + GoogleAuthManager.describeScope(it), style = MaterialTheme.typography.bodySmall) }
                            Text("Visibilidad de las subidas: siempre PRIVADO", style = MaterialTheme.typography.bodySmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                FilledTonalButton(onClick = vm::testConnection, enabled = !busy) { Text("Comprobar conexión") }
                                OutlinedButton(onClick = onReauthorize) { Text("Volver a autorizar") }
                                OutlinedButton(onClick = onChangeChannel) { Text("Cambiar de canal") }
                                OutlinedButton(onClick = { confirmDisconnect = true }) {
                                    Text("Desconectar", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }

                SectionTitle("Subidas")
                NavRow(Icons.Outlined.CloudUpload, "Cola de subidas", "Progreso, errores y reintentos", onOpenUploads)
                SwitchRow("Subir automáticamente", "Al importar un archivo, subirlo a YouTube como privado", settings.autoUpload, vm::setAutoUpload)
                SwitchRow("Solo con Wi-Fi", "Esperar a una red sin límite de datos para subir", settings.wifiOnly, vm::setWifiOnly)
                SwitchRow("Liberar espacio automáticamente",
                    "Eliminar la copia temporal cuando YouTube confirme que el vídeo está procesado (nunca se borra el original)",
                    settings.autoDeleteTemp, vm::setAutoDeleteTemp)

                SectionTitle("Apariencia")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { m ->
                        FilterChip(selected = settings.themeMode == m, onClick = { vm.setTheme(m) }, label = { Text(m.label) })
                    }
                }
                SwitchRow("Colores dinámicos", "Usar los colores del fondo de pantalla (Android 12+)", settings.dynamicColor, vm::setDynamicColor)

                SectionTitle("Datos")
                NavRow(Icons.Outlined.Backup, "Copias de seguridad", "Exportar, importar y recuperar la biblioteca (JSON)", onOpenBackups)
                NavRow(Icons.Outlined.Storage, "Almacenamiento", "Espacio ocupado y limpieza de archivos temporales", onOpenStorage)

                SectionTitle("Configuración de Google Cloud")
                Text(
                    "Para conectar la cuenta, el proyecto de Google Cloud debe tener habilitada YouTube Data API v3 y un cliente OAuth " +
                        "de tipo Android con estos datos:",
                    style = MaterialTheme.typography.bodySmall
                )
                Labeled("Nombre del paquete", GoogleAuthManager.PACKAGE)
                Labeled("Huella SHA-1 del certificado", vm.sha1 ?: "no disponible")

                SectionTitle("Actualizaciones")
                Labeled("Versión instalada", vm.version)
                updateState.lastCheckAt?.let { Labeled("Última comprobación", formatDateTime(it)) }
                updateState.lastMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                Text(
                    "La app comprueba al abrirse y una vez al día si hay una versión nueva publicada en GitHub y te avisa para instalarla.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilledTonalButton(onClick = onCheckUpdates, enabled = !updateState.checking) {
                    Icon(Icons.Outlined.SystemUpdate, null, Modifier.size(18.dp))
                    Text(if (updateState.checking) "  Comprobando…" else "  Buscar actualizaciones")
                }

                SectionTitle("Acerca de")
                Text(UpdateConfig.GITHUB_URL, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable { openUrl(context, UpdateConfig.GITHUB_URL) }.padding(vertical = 8.dp))
            }
        }
    }

    if (confirmDisconnect) {
        ConfirmDialog(
            "¿Desconectar la cuenta de Google?",
            "Se revocará el acceso de RecopilaVideos a YouTube y se borrará la configuración. Tu biblioteca y tus vídeos de YouTube no se eliminan.",
            "Desconectar", vm::disconnect, { confirmDisconnect = false }, destructive = true
        )
    }
}

@Composable
private fun Labeled(label: String, value: String) {
    Column(Modifier.padding(vertical = 2.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        trailingContent = { Switch(checked = checked, onCheckedChange = onChange) },
        modifier = Modifier.clickable { onChange(!checked) }
    )
}

@Composable
private fun NavRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    ListItem(
        leadingContent = { Icon(icon, null) },
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        trailingContent = { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null) },
        modifier = Modifier.clickable(onClick = onClick)
    )
}
