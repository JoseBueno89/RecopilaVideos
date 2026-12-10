package com.recopilavideos.app.data.prefs

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Información de la conexión con Google. NO contiene contraseñas ni tokens: los tokens
 * de acceso los emite y renueva Google Play Services bajo demanda.
 */
@Serializable
data class GoogleConnection(
    val accountEmail: String? = null,
    val channelId: String? = null,
    val channelTitle: String? = null,
    val channelThumbnailUrl: String? = null,
    val grantedScopes: List<String> = emptyList(),
    val setupCompleted: Boolean = false,
    val connectedAt: Long? = null,
    val lastCheckAt: Long? = null,
    val lastCheckOk: Boolean? = null,
    val lastCheckMessage: String? = null,
    val needsReauth: Boolean = false,
) {
    val isConfigured: Boolean get() = setupCompleted && channelId != null
}

/**
 * Guarda la configuración cifrada con AES-256-GCM usando una clave no exportable
 * del Android Keystore.
 */
class SecureConnectionStore(context: Context) {
    private val prefs = context.getSharedPreferences("secure_connection", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _state = MutableStateFlow(load())
    val state: StateFlow<GoogleConnection> = _state.asStateFlow()
    val current: GoogleConnection get() = _state.value

    @Synchronized
    fun update(transform: (GoogleConnection) -> GoogleConnection) {
        val next = transform(_state.value)
        save(next)
        _state.value = next
    }

    @Synchronized
    fun clear() {
        prefs.edit().clear().apply()
        _state.value = GoogleConnection()
    }

    private fun load(): GoogleConnection {
        val payload = prefs.getString(KEY_DATA, null) ?: return GoogleConnection()
        val iv = prefs.getString(KEY_IV, null) ?: return GoogleConnection()
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
            val plain = cipher.doFinal(Base64.decode(payload, Base64.NO_WRAP))
            json.decodeFromString(GoogleConnection.serializer(), plain.toString(Charsets.UTF_8))
        } catch (e: Exception) {
            // Clave perdida (p. ej. restauración en otro dispositivo): se pide configurar de nuevo.
            GoogleConnection()
        }
    }

    private fun save(conn: GoogleConnection) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(json.encodeToString(GoogleConnection.serializer(), conn).toByteArray())
        prefs.edit()
            .putString(KEY_DATA, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .putString(KEY_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .apply()
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    private companion object {
        const val ALIAS = "recopilavideos_connection_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_DATA = "data"
        const val KEY_IV = "iv"
    }
}
