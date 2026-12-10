package com.recopilavideos.app.youtube

import android.accounts.Account
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.recopilavideos.app.data.prefs.SecureConnectionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.security.MessageDigest

/** Se lanza cuando hace falta la intervención del usuario para (re)autorizar. */
class AuthRequiredException(
    val pendingIntent: PendingIntent?,
    message: String,
) : Exception(message)

/**
 * Autorización OAuth 2.0 mediante la API oficial de Google Identity Services para Android
 * (AuthorizationClient). Google Play Services emite y renueva los tokens de acceso; la app
 * no guarda contraseñas, ni tokens de actualización, ni secretos de cliente.
 */
class GoogleAuthManager(
    private val context: Context,
    private val store: SecureConnectionStore,
    private val api: YouTubeApi,
) {
    private val client = Identity.getAuthorizationClient(context)
    private val mutex = Mutex()
    @Volatile private var cachedToken: String? = null
    @Volatile private var cachedAt: Long = 0

    fun buildRequest(accountEmail: String?): AuthorizationRequest =
        AuthorizationRequest.builder()
            .setRequestedScopes(SCOPES.map { Scope(it) })
            .apply { accountEmail?.let { setAccount(Account(it, "com.google")) } }
            .build()

    /** Inicia la autorización. Si devuelve `hasResolution()`, la UI debe lanzar el PendingIntent. */
    suspend fun authorize(accountEmail: String?): AuthorizationResult =
        client.authorize(buildRequest(accountEmail)).await()

    fun resultFromIntent(data: Intent?): AuthorizationResult =
        client.getAuthorizationResultFromIntent(data)

    /** Registra un token recién obtenido de forma interactiva. */
    fun remember(token: String) {
        cachedToken = token
        cachedAt = System.currentTimeMillis()
    }

    /**
     * Devuelve un token de acceso válido sin interacción. Si Google necesita que el usuario
     * vuelva a dar su consentimiento (permisos revocados, cuenta eliminada…), lanza
     * [AuthRequiredException] y marca la conexión como "requiere autorización".
     */
    suspend fun accessToken(forceRefresh: Boolean = false): String = mutex.withLock {
        val now = System.currentTimeMillis()
        val cached = cachedToken
        if (!forceRefresh && cached != null && now - cachedAt < TOKEN_REUSE_MS) return cached
        if (forceRefresh && cached != null) invalidate(cached)

        val conn = store.current
        val result = try {
            authorize(conn.accountEmail)
        } catch (e: ApiException) {
            throw AuthRequiredException(null, explain(e))
        } catch (e: Exception) {
            throw AuthRequiredException(null, "No se pudo contactar con Google Play Services: ${e.message}")
        }
        if (result.hasResolution()) {
            cachedToken = null
            store.update { it.copy(needsReauth = true) }
            throw AuthRequiredException(
                result.pendingIntent,
                "Google necesita que vuelvas a autorizar RecopilaVideos para acceder a YouTube."
            )
        }
        val token = result.accessToken
            ?: throw AuthRequiredException(null, "Google no ha devuelto un token de acceso.")
        if (conn.needsReauth) store.update { it.copy(needsReauth = false) }
        cachedToken = token
        cachedAt = now
        token
    }

    /** Elimina un token de la caché de Google Play Services (p. ej. tras un 401). */
    suspend fun invalidate(token: String) {
        cachedToken = null
        withContext(Dispatchers.IO) {
            runCatching { GoogleAuthUtil.clearToken(context, token) }
        }
    }

    /**
     * Desconecta la cuenta: revoca la concesión OAuth en Google (equivale a quitar el acceso
     * desde myaccount.google.com) y borra la configuración local.
     */
    suspend fun disconnect(): Boolean {
        var revoked = false
        val token = cachedToken ?: runCatching {
            val r = authorize(store.current.accountEmail)
            if (r.hasResolution()) null else r.accessToken
        }.getOrNull()
        if (token != null) {
            revoked = runCatching { api.revokeToken(token) }.isSuccess
            invalidate(token)
        }
        cachedToken = null
        store.clear()
        return revoked
    }

    fun explain(e: ApiException): String = when (e.statusCode) {
        CommonStatusCodes.DEVELOPER_ERROR ->
            "Google ha rechazado la aplicación (DEVELOPER_ERROR). Comprueba en Google Cloud que existe un " +
                "cliente OAuth de tipo Android con el paquete $PACKAGE y la huella SHA-1 ${signingSha1(context) ?: "de esta APK"}."
        CommonStatusCodes.NETWORK_ERROR -> "Sin conexión con Google. Comprueba tu conexión a Internet."
        CommonStatusCodes.CANCELED ->
            "Google ha cancelado la autorización. Si no la cancelaste tú, revisa que tu cuenta esté añadida como " +
                "usuario de prueba y que el cliente OAuth Android tenga el paquete y la SHA-1 correctos."
        CommonStatusCodes.INTERNAL_ERROR ->
            "Error interno de Google al autorizar. Suele deberse a que la pantalla de consentimiento OAuth no está completa " +
                "o a que el proyecto no tiene habilitada YouTube Data API v3."
        CommonStatusCodes.SIGN_IN_REQUIRED -> "Inicia sesión con una cuenta de Google en el dispositivo."
        CommonStatusCodes.API_NOT_CONNECTED -> "Google Play Services no está disponible o está desactualizado."
        else -> "Error de autorización de Google (código ${e.statusCode}): ${e.message.orEmpty()}"
    }

    companion object {
        const val PACKAGE = "com.recopilavideos.app"
        const val SCOPE_UPLOAD = "https://www.googleapis.com/auth/youtube.upload"
        const val SCOPE_READONLY = "https://www.googleapis.com/auth/youtube.readonly"
        const val SCOPE_EMAIL = "https://www.googleapis.com/auth/userinfo.email"
        val SCOPES = listOf(SCOPE_UPLOAD, SCOPE_READONLY, SCOPE_EMAIL)
        private const val TOKEN_REUSE_MS = 20 * 60 * 1000L

        fun describeScope(scope: String): String = when (scope) {
            SCOPE_UPLOAD -> "Subir vídeos a YouTube (youtube.upload)"
            SCOPE_READONLY -> "Consultar tu canal y el estado de tus vídeos (youtube.readonly)"
            SCOPE_EMAIL, "email" -> "Ver la dirección de correo de la cuenta (userinfo.email)"
            "openid" -> "Identificación básica (openid)"
            else -> scope.substringAfterLast('/')
        }

        /** Huella SHA-1 del certificado con el que se firmó esta instalación. */
        @Suppress("DEPRECATION")
        fun signingSha1(context: Context): String? = runCatching {
            val pm = context.packageManager
            val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                info.signingInfo?.apkContentsSigners
            } else {
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures
            }
            val cert = signatures?.firstOrNull()?.toByteArray() ?: return null
            MessageDigest.getInstance("SHA-1").digest(cert).joinToString(":") { "%02X".format(it) }
        }.getOrNull()
    }
}
