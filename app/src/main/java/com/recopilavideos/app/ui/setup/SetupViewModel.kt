package com.recopilavideos.app.ui.setup

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.common.api.ApiException
import com.recopilavideos.app.AppContainer
import com.recopilavideos.app.youtube.ChannelInfo
import com.recopilavideos.app.youtube.GoogleAuthManager
import com.recopilavideos.app.youtube.YouTubeApiException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

enum class SetupStep { WELCOME, CHANNEL, CONFIRM }

/** Modo de entrada al asistente. */
enum class SetupMode { FIRST_RUN, REAUTHORIZE, CHANGE_CHANNEL }

data class SetupUiState(
    val step: SetupStep = SetupStep.WELCOME,
    val loading: Boolean = false,
    val error: String? = null,
    val accountEmail: String? = null,
    val channels: List<ChannelInfo> = emptyList(),
    val selectedChannelId: String? = null,
    val grantedScopes: List<String> = emptyList(),
    val connectionVerified: Boolean = false,
    val pendingIntent: PendingIntent? = null,
    val finished: Boolean = false,
    val sha1: String? = null,
    /** Mostrar la lista de comprobación de Google Cloud junto al error. */
    val showChecklist: Boolean = false,
) {
    val selectedChannel: ChannelInfo? get() = channels.firstOrNull { it.id == selectedChannelId }
}

class SetupViewModel(
    private val container: AppContainer,
    val mode: SetupMode,
) : ViewModel() {
    private val auth = container.auth
    private val api = container.youTubeApi
    private val _state = MutableStateFlow(
        SetupUiState(sha1 = GoogleAuthManager.signingSha1(container.appContext))
    )
    val state: StateFlow<SetupUiState> = _state.asStateFlow()
    private var requestedAccount: String? = null

    init {
        if (mode == SetupMode.REAUTHORIZE) {
            requestedAccount = container.connection.current.accountEmail
        }
    }

    /** Paso 1: solicitar autorización OAuth 2.0 (youtube.upload + youtube.readonly + email). */
    fun connect(accountEmail: String? = requestedAccount) {
        requestedAccount = accountEmail
        _state.update { it.copy(loading = true, error = null, showChecklist = false) }
        viewModelScope.launch {
            try {
                val result = auth.authorize(accountEmail)
                if (result.hasResolution()) {
                    _state.update { it.copy(pendingIntent = result.pendingIntent) }
                } else {
                    onAuthorized(result)
                }
            } catch (e: ApiException) {
                _state.update { it.copy(loading = false, error = auth.explain(e), showChecklist = true) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = "No se pudo iniciar la autorización: ${e.message}") }
            }
        }
    }

    fun onPendingIntentLaunched() = _state.update { it.copy(pendingIntent = null) }

    fun onResolutionResult(resultCode: Int, data: Intent?) {
        viewModelScope.launch {
            // Aunque Google devuelva RESULT_CANCELED, el Intent suele traer el motivo real
            // (cliente OAuth mal configurado, cuenta no autorizada como usuario de prueba…).
            val parsed = runCatching { if (data != null) auth.resultFromIntent(data) else null }
            val apiError = parsed.exceptionOrNull() as? ApiException
            val result = parsed.getOrNull()
            when {
                apiError != null -> _state.update {
                    it.copy(loading = false, error = auth.explain(apiError), showChecklist = true)
                }
                resultCode == Activity.RESULT_OK && result != null -> onAuthorized(result)
                result?.accessToken != null -> onAuthorized(result)
                else -> _state.update {
                    it.copy(
                        loading = false, showChecklist = true,
                        error = "Google ha cerrado la autorización sin conceder el acceso. Si no la has cancelado tú, " +
                            "casi siempre se debe a la configuración del proyecto de Google Cloud (revisa la lista de abajo)."
                    )
                }
            }
        }
    }

    private suspend fun onAuthorized(result: AuthorizationResult) {
        val token = result.accessToken
        if (token == null) {
            _state.update { it.copy(loading = false, error = "Google no ha devuelto un token de acceso.") }
            return
        }
        val missing = listOf(GoogleAuthManager.SCOPE_UPLOAD, GoogleAuthManager.SCOPE_READONLY) - result.grantedScopes.toSet()
        if (missing.isNotEmpty()) {
            _state.update {
                it.copy(loading = false, error = "No se han concedido todos los permisos necesarios: " +
                    missing.joinToString { s -> GoogleAuthManager.describeScope(s) })
            }
            return
        }
        auth.remember(token)
        try {
            @Suppress("DEPRECATION")
            val email = api.userEmail(token) ?: result.toGoogleSignInAccount()?.email ?: requestedAccount
            // Paso 2: consultar los canales REALES de la cuenta mediante YouTube Data API.
            val channels = api.myChannels(token)
            if (channels.isEmpty()) {
                _state.update {
                    it.copy(loading = false, accountEmail = email,
                        error = "La cuenta ${email ?: ""} no tiene ningún canal de YouTube. Crea un canal en la app de YouTube (Tu canal › Crear canal) y vuelve a intentarlo.")
                }
                return
            }
            val current = container.connection.current.channelId
            val preselected = channels.firstOrNull { it.id == current }?.id ?: channels.singleOrNull()?.id
            _state.update {
                it.copy(
                    loading = false, error = null, step = SetupStep.CHANNEL, accountEmail = email,
                    channels = channels, selectedChannelId = preselected, grantedScopes = result.grantedScopes,
                    connectionVerified = true,
                )
            }
        } catch (e: YouTubeApiException) {
            _state.update { it.copy(loading = false, error = e.userMessage) }
        } catch (e: IOException) {
            _state.update { it.copy(loading = false, error = "Sin conexión con YouTube: ${e.message}") }
        }
    }

    fun selectChannel(id: String) = _state.update { it.copy(selectedChannelId = id) }

    fun toConfirm() {
        if (_state.value.selectedChannel != null) _state.update { it.copy(step = SetupStep.CONFIRM) }
    }

    fun back() = _state.update {
        when (it.step) {
            SetupStep.CONFIRM -> it.copy(step = SetupStep.CHANNEL)
            SetupStep.CHANNEL -> it.copy(step = SetupStep.WELCOME)
            SetupStep.WELCOME -> it
        }
    }

    /** Paso 4: guardar la configuración (cifrada) y reanudar subidas pendientes. */
    fun finish() {
        val s = _state.value
        val channel = s.selectedChannel ?: return
        container.connection.update {
            it.copy(
                accountEmail = s.accountEmail,
                channelId = channel.id,
                channelTitle = channel.title,
                channelThumbnailUrl = channel.thumbnailUrl,
                grantedScopes = s.grantedScopes,
                setupCompleted = true,
                connectedAt = System.currentTimeMillis(),
                lastCheckAt = System.currentTimeMillis(),
                lastCheckOk = true,
                lastCheckMessage = "Conexión verificada durante la configuración.",
                needsReauth = false,
            )
        }
        container.settings.update { it.copy(setupPostponed = false) }
        viewModelScope.launch {
            container.repository.resumeAfterAuthorization()
            container.repository.enqueuePendingUploads()
            _state.update { it.copy(finished = true) }
        }
    }

    fun postpone() {
        container.settings.update { it.copy(setupPostponed = true) }
        _state.update { it.copy(finished = true) }
    }
}
