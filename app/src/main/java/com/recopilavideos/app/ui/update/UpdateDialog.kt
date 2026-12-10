package com.recopilavideos.app.ui.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.recopilavideos.app.ui.common.formatBytes
import com.recopilavideos.app.update.ReleaseInfo
import com.recopilavideos.app.update.UpdateManager
import kotlinx.coroutines.launch

/** Diálogo que anuncia una nueva versión y gestiona su descarga e instalación. */
@Composable
fun UpdateDialog(manager: UpdateManager, release: ReleaseInfo, onClose: () -> Unit) {
    val state by manager.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val downloading = state.downloadProgress != null

    AlertDialog(
        onDismissRequest = { if (!downloading) onClose() },
        icon = { Icon(Icons.Outlined.SystemUpdate, null) },
        title = { Text("Nueva versión disponible") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("RecopilaVideos ${release.version} está disponible. Tienes instalada la ${manager.currentVersion}.")
                release.apkSize?.let { Text("Tamaño: ${formatBytes(it)}", style = MaterialTheme.typography.bodySmall) }
                if (release.notes.isNotBlank()) {
                    Text("Novedades:", style = MaterialTheme.typography.labelLarge)
                    Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                        Text(release.notes, style = MaterialTheme.typography.bodySmall)
                    }
                }
                state.downloadProgress?.let { p ->
                    LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                    Text("Descargando… ${(p * 100).toInt()} %", style = MaterialTheme.typography.bodySmall)
                }
                if (state.needsInstallPermission) {
                    Text(
                        "Para instalar la actualización, permite que RecopilaVideos instale aplicaciones " +
                            "(«Permitir de esta fuente») y vuelve aquí para pulsar «Instalar».",
                        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall
                    )
                }
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                Text(
                    "Tus vídeos, categorías y ajustes se conservan al actualizar.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            when {
                downloading -> Unit
                state.needsInstallPermission -> Column {
                    TextButton(onClick = manager::openInstallPermissionSettings) { Text("Conceder permiso") }
                    TextButton(onClick = { manager.clearError(); manager.installReady() }) { Text("Instalar") }
                }
                state.readyApk?.exists() == true && state.readyApk?.name?.contains(release.version) == true ->
                    TextButton(onClick = manager::installReady) { Text("Instalar") }
                else -> TextButton(onClick = { scope.launch { manager.downloadAndInstall(release) } }) {
                    Text("Actualizar ahora")
                }
            }
        },
        dismissButton = {
            if (!downloading) {
                TextButton(onClick = { manager.dismiss(release); manager.clearError(); onClose() }) { Text("Más tarde") }
            }
        }
    )
}
