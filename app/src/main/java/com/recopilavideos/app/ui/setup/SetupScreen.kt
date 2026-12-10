package com.recopilavideos.app.ui.setup

import android.accounts.AccountManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Surface
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.recopilavideos.app.youtube.GoogleAuthManager

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupScreen(vm: SetupViewModel, onFinished: () -> Unit, onClose: (() -> Unit)?) {
    val state by vm.state.collectAsStateWithLifecycle()

    val authLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        vm.onResolutionResult(it.resultCode, it.data)
    }
    val accountLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val name = r.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
        if (name != null) vm.connect(name)
    }
    fun chooseAccount() {
        accountLauncher.launch(
            AccountManager.newChooseAccountIntent(null, null, arrayOf("com.google"), null, null, null, null)
        )
    }

    LaunchedEffect(state.pendingIntent) {
        state.pendingIntent?.let {
            authLauncher.launch(IntentSenderRequest.Builder(it).build())
            vm.onPendingIntentLaunched()
        }
    }
    LaunchedEffect(state.finished) { if (state.finished) onFinished() }
    BackHandler(enabled = state.step != SetupStep.WELCOME) { vm.back() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(when (vm.mode) {
                    SetupMode.FIRST_RUN -> "Configuración inicial"
                    SetupMode.REAUTHORIZE -> "Volver a autorizar"
                    SetupMode.CHANGE_CHANNEL -> "Cambiar de canal"
                }) },
                navigationIcon = {
                    if (state.step != SetupStep.WELCOME) {
                        IconButton(onClick = vm::back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Atrás") }
                    } else if (onClose != null) {
                        IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Cerrar") }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            StepIndicator(state.step)
            Spacer(Modifier.height(16.dp))
            Column(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
                AnimatedContent(state.step, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "step") { step ->
                    when (step) {
                        SetupStep.WELCOME -> WelcomeStep(
                            mode = vm.mode,
                            loading = state.loading,
                            onConnect = { if (vm.mode == SetupMode.CHANGE_CHANNEL) chooseAccount() else vm.connect() },
                            onOtherAccount = ::chooseAccount,
                            onPostpone = if (vm.mode == SetupMode.FIRST_RUN) vm::postpone else null,
                        )
                        SetupStep.CHANNEL -> ChannelStep(state, vm::selectChannel, vm::toConfirm, ::chooseAccount)
                        SetupStep.CONFIRM -> ConfirmStep(state, vm::finish)
                    }
                }
                state.error?.let { ErrorCard(it, state.sha1, state.showChecklist) }
            }
        }
    }
}

@Composable
private fun StepIndicator(step: SetupStep) {
    val labels = listOf("Cuenta", "Canal", "Confirmación")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        labels.forEachIndexed { i, label ->
            val active = i <= step.ordinal
            Text(
                "${i + 1}. $label",
                style = MaterialTheme.typography.labelLarge,
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (i == step.ordinal) FontWeight.Bold else FontWeight.Normal
            )
        }
    }
}

@Composable
private fun WelcomeStep(
    mode: SetupMode,
    loading: Boolean,
    onConnect: () -> Unit,
    onOtherAccount: () -> Unit,
    onPostpone: (() -> Unit)?,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(Icons.Outlined.VideoLibrary, null, Modifier.size(84.dp), tint = MaterialTheme.colorScheme.primary)
        Text(
            "Bienvenido a RecopilaVideos",
            style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center
        )
        Text(
            "Conecta tu cuenta de Google para almacenar tus vídeos en tu canal privado de YouTube.",
            style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center
        )
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Qué permisos se solicitan", style = MaterialTheme.typography.titleSmall)
                GoogleAuthManager.SCOPES.forEach {
                    Text("• " + GoogleAuthManager.describeScope(it), style = MaterialTheme.typography.bodyMedium)
                }
                Text(
                    "RecopilaVideos no ve ni guarda tu contraseña. La autorización la gestiona Google y puedes revocarla en cualquier momento.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Button(onClick = onConnect, enabled = !loading, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            if (loading) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            else Text(if (mode == SetupMode.CHANGE_CHANNEL) "ELEGIR CUENTA DE GOOGLE" else "CONECTAR CON GOOGLE")
        }
        if (mode != SetupMode.CHANGE_CHANNEL) {
            TextButton(onClick = onOtherAccount, enabled = !loading) { Text("Elegir otra cuenta de Google") }
        }
        if (onPostpone != null) {
            TextButton(onClick = onPostpone, enabled = !loading) { Text("Configurar más tarde") }
            Text(
                "Podrás organizar tu biblioteca sin conexión; las subidas quedarán pendientes hasta que conectes la cuenta.",
                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ChannelStep(
    state: SetupUiState,
    onSelect: (String) -> Unit,
    onContinue: () -> Unit,
    onOtherAccount: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Selecciona el canal de destino", style = MaterialTheme.typography.titleLarge)
        Text(
            "Canales de YouTube de ${state.accountEmail ?: "la cuenta autorizada"}, obtenidos de YouTube Data API:",
            style = MaterialTheme.typography.bodyMedium
        )
        state.channels.forEach { ch ->
            val selected = ch.id == state.selectedChannelId
            Card(
                modifier = Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton) { onSelect(ch.id) },
                colors = CardDefaults.cardColors(
                    containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerLow
                )
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(
                        model = ch.thumbnailUrl, contentDescription = "Imagen del canal ${ch.title}",
                        modifier = Modifier.size(56.dp).clip(CircleShape)
                    )
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(ch.title, style = MaterialTheme.typography.titleMedium)
                        ch.customUrl?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                        Text("ID: ${ch.id}", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    RadioButton(selected = selected, onClick = { onSelect(ch.id) })
                }
            }
        }
        PrivateNotice()
        Text(
            "Si gestionas un canal de marca, Google lo asocia a la autorización de la cuenta. Si no aparece el canal que esperas, elige otra cuenta.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Button(onClick = onContinue, enabled = state.selectedChannel != null, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text("CONTINUAR")
        }
        OutlinedButton(onClick = onOtherAccount, modifier = Modifier.fillMaxWidth()) { Text("Usar otra cuenta de Google") }
    }
}

@Composable
private fun PrivateNotice() {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Lock, null)
            Text(
                "Los vídeos se subirán SIEMPRE con visibilidad PRIVADA. Nunca como públicos ni como ocultos.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = 12.dp)
            )
        }
    }
}

@Composable
private fun ConfirmStep(state: SetupUiState, onFinish: () -> Unit) {
    val ch = state.selectedChannel ?: return
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Confirma la configuración", style = MaterialTheme.typography.titleLarge)
        Card(shape = MaterialTheme.shapes.large, border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                InfoRow("Cuenta de Google conectada", state.accountEmail ?: "(no disponible)")
                HorizontalDivider()
                InfoRow("Canal seleccionado", ch.title)
                InfoRow("Identificador del canal", ch.id)
                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (state.connectionVerified) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline, null,
                        tint = if (state.connectionVerified) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                    )
                    Text(
                        if (state.connectionVerified) "Estado de conexión: conectado y verificado con YouTube Data API"
                        else "Estado de conexión: sin verificar",
                        Modifier.padding(start = 8.dp)
                    )
                }
                HorizontalDivider()
                Text("Permisos concedidos", style = MaterialTheme.typography.labelLarge)
                state.grantedScopes.forEach {
                    Text("• " + GoogleAuthManager.describeScope(it), style = MaterialTheme.typography.bodyMedium)
                }
                InfoRow("Visibilidad de las subidas", "Privado")
            }
        }
        Button(onClick = onFinish, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("FINALIZAR CONFIGURACIÓN") }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun ErrorCard(message: String, sha1: String?, showChecklist: Boolean) {
    val clipboard = LocalClipboardManager.current
    Column(Modifier.fillMaxWidth().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.ErrorOutline, null, tint = MaterialTheme.colorScheme.onErrorContainer)
                    Text("No se pudo completar la conexión", Modifier.padding(start = 8.dp),
                        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onErrorContainer)
                }
                Text(message, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (showChecklist) {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Revisa en console.cloud.google.com", style = MaterialTheme.typography.titleSmall)
                    CheckItem("1", "APIs y servicios › Biblioteca: «YouTube Data API v3» está HABILITADA.")
                    CheckItem("2", "Google Auth Platform › Público: tu cuenta de Gmail aparece en «Usuarios de prueba» (si el proyecto está en modo Prueba).")
                    CheckItem("3", "Google Auth Platform › Acceso a datos: añadidos los permisos youtube.upload, youtube.readonly y userinfo.email.")
                    CheckItem("4", "Clientes › un cliente de tipo ANDROID con exactamente este paquete y esta SHA-1 (en el mismo proyecto):")
                    CopyRow("Paquete", GoogleAuthManager.PACKAGE) { clipboard.setText(AnnotatedString(it)) }
                    CopyRow("SHA-1", sha1 ?: "no disponible") { clipboard.setText(AnnotatedString(it)) }
                    Text(
                        "Tras crear o corregir el cliente, espera unos 5–10 minutos antes de volver a intentarlo.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun CheckItem(number: String, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(24.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Text(number, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
        Text(text, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun CopyRow(label: String, value: String, onCopy: (String) -> Unit) {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            }
            IconButton(onClick = { onCopy(value) }) { Icon(Icons.Outlined.ContentCopy, "Copiar $label") }
        }
    }
}
