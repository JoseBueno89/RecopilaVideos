package com.recopilavideos.app.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.recopilavideos.app.BuildConfig
import com.recopilavideos.app.youtube.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

data class UpdateState(
    val checking: Boolean = false,
    val available: ReleaseInfo? = null,
    val lastCheckAt: Long? = null,
    val lastMessage: String? = null,
    /** 0..1 durante la descarga, null si no se descarga. */
    val downloadProgress: Float? = null,
    val readyApk: File? = null,
    val error: String? = null,
    /** true cuando el usuario debe permitir "instalar apps desconocidas" para RecopilaVideos. */
    val needsInstallPermission: Boolean = false,
)

/** Comprueba, descarga e instala nuevas versiones publicadas en GitHub Releases. */
class UpdateManager(
    private val context: Context,
    private val client: OkHttpClient,
    private val checker: UpdateChecker = UpdateChecker(client),
) {
    private val prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(UpdateState(lastCheckAt = prefs.getLong("lastCheck", 0).takeIf { it > 0 }))
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    val currentVersion: String get() = BuildConfig.VERSION_NAME
    val isConfigured: Boolean get() = !UpdateConfig.GITHUB_REPO.contains("{{")

    /** Versión que el usuario pidió no volver a mostrar automáticamente. */
    var dismissedVersion: String?
        get() = prefs.getString("dismissed", null)
        set(v) { prefs.edit().putString("dismissed", v).apply() }

    var notifiedVersion: String?
        get() = prefs.getString("notified", null)
        set(v) { prefs.edit().putString("notified", v).apply() }

    /** @return la nueva versión disponible o null si la app está al día. */
    suspend fun check(): ReleaseInfo? {
        if (!isConfigured) return null
        _state.update { it.copy(checking = true, error = null) }
        return try {
            val latest = checker.latest()
            val newer = latest?.takeIf { UpdateChecker.isNewer(it.version, currentVersion) }
            val now = System.currentTimeMillis()
            prefs.edit().putLong("lastCheck", now).apply()
            _state.update {
                it.copy(
                    checking = false, available = newer, lastCheckAt = now,
                    lastMessage = if (newer != null) "Nueva versión ${newer.version} disponible."
                    else "RecopilaVideos está actualizada (versión $currentVersion)."
                )
            }
            newer
        } catch (e: Exception) {
            _state.update { it.copy(checking = false, lastMessage = "No se pudo comprobar si hay actualizaciones: ${e.message}") }
            null
        }
    }

    fun shouldPrompt(release: ReleaseInfo) = dismissedVersion != release.version

    fun dismiss(release: ReleaseInfo) {
        dismissedVersion = release.version
    }

    fun clearError() = _state.update { it.copy(error = null, needsInstallPermission = false) }

    /** Descarga la APK de la Release y, si es válida, abre el instalador de Android. */
    suspend fun downloadAndInstall(release: ReleaseInfo) {
        _state.update { it.copy(downloadProgress = 0f, error = null, needsInstallPermission = false) }
        try {
            val apk = download(release)
            verify(apk)
            _state.update { it.copy(downloadProgress = null, readyApk = apk) }
            install(apk)
        } catch (e: Exception) {
            _state.update { it.copy(downloadProgress = null, error = e.message ?: "No se pudo descargar la actualización.") }
        }
    }

    /** Reintenta la instalación de una APK ya descargada (p. ej. tras conceder el permiso). */
    fun installReady() {
        _state.value.readyApk?.takeIf { it.exists() }?.let { install(it) }
    }

    private suspend fun download(release: ReleaseInfo): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val target = File(dir, "RecopilaVideos-${release.version}.apk")
        val req = Request.Builder().url(release.apkUrl).header("User-Agent", "RecopilaVideos-Android").get().build()
        client.newCall(req).await().use { resp ->
            if (!resp.isSuccessful) throw IOException("La descarga ha fallado (HTTP ${resp.code}).")
            val body = resp.body ?: throw IOException("Respuesta vacía.")
            val total = body.contentLength().takeIf { it > 0 } ?: release.apkSize ?: -1
            body.byteStream().use { input ->
                target.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) _state.update { it.copy(downloadProgress = (done.toFloat() / total).coerceIn(0f, 1f)) }
                    }
                }
            }
        }
        target
    }

    /** Comprueba que la APK es de RecopilaVideos, más reciente y firmada con la misma clave. */
    @Suppress("DEPRECATION")
    private fun verify(apk: File) {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES
        else PackageManager.GET_SIGNATURES
        val info = pm.getPackageArchiveInfo(apk.absolutePath, flags)
            ?: run { apk.delete(); throw IOException("El archivo descargado no es una APK válida.") }
        if (info.packageName != context.packageName) {
            apk.delete(); throw IOException("La APK descargada no corresponde a RecopilaVideos.")
        }
        val newCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()
        if (newCode <= BuildConfig.VERSION_CODE) {
            apk.delete(); throw IOException("La APK descargada no es más reciente que la instalada.")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val downloaded = info.signingInfo?.apkContentsSigners?.map { sha256(it.toByteArray()) }?.toSet()
            val installed = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                .signingInfo?.apkContentsSigners?.map { sha256(it.toByteArray()) }?.toSet()
            if (downloaded != null && installed != null && downloaded != installed) {
                apk.delete(); throw IOException("La APK descargada está firmada con otra clave; se ha descartado por seguridad.")
            }
        }
    }

    private fun install(apk: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            _state.update { it.copy(needsInstallPermission = true) }
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    /** Abre los ajustes del sistema para permitir que RecopilaVideos instale actualizaciones. */
    fun openInstallPermissionSettings() {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
