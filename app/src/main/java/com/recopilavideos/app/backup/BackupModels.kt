package com.recopilavideos.app.backup

import com.recopilavideos.app.data.model.UploadStatus
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Formato de copia de seguridad. Contiene la biblioteca y los enlaces de YouTube, pero
 * NUNCA tokens OAuth, cuentas ni otras credenciales.
 */
@Serializable
data class BackupFile(
    val format: String = FORMAT,
    val version: Int = VERSION,
    val exportedAt: Long,
    val appVersion: String,
    val categories: List<BackupCategory> = emptyList(),
    val hashtags: List<String> = emptyList(),
    val videos: List<BackupVideo> = emptyList(),
) {
    companion object {
        const val FORMAT = "recopilavideos-backup"
        const val VERSION = 1
    }
}

@Serializable
data class BackupCategory(
    val name: String,
    val youtubeCategoryId: String = "26",
    val subcategories: List<String> = emptyList(),
)

@Serializable
data class BackupVideo(
    val originalUrl: String? = null,
    val platform: String,
    val title: String,
    val notes: String = "",
    val thumbnailUrl: String? = null,
    val category: String? = null,
    val subcategory: String? = null,
    val hashtags: List<String> = emptyList(),
    val addedAt: Long,
    val favorite: Boolean = false,
    val uploadStatus: String,
    val youtubeVideoId: String? = null,
    val youtubeUrl: String? = null,
    val channelId: String? = null,
    val privacyStatus: String? = null,
    val processingStatus: String? = null,
    val uploadedAt: Long? = null,
    val fileFingerprint: String? = null,
    val acquisitionNote: String? = null,
    val linkedFromChannel: Boolean = false,
)

data class ImportReport(val added: Int, val merged: Int, val skipped: Int, val categoriesAdded: Int) {
    val summary: String
        get() = "Añadidos: $added · Duplicados combinados: $merged · Sin cambios: $skipped" +
            if (categoriesAdded > 0) " · Categorías nuevas: $categoriesAdded" else ""
}

object BackupCodec {
    val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(file: BackupFile): String = json.encodeToString(BackupFile.serializer(), file)

    fun decode(text: String): BackupFile {
        val file = try {
            json.decodeFromString(BackupFile.serializer(), text)
        } catch (e: Exception) {
            throw IllegalArgumentException("El archivo no es una copia de seguridad válida de RecopilaVideos.")
        }
        require(file.format == BackupFile.FORMAT) { "El archivo no es una copia de seguridad de RecopilaVideos." }
        require(file.version <= BackupFile.VERSION) {
            "La copia procede de una versión más reciente de la app (v${file.version}). Actualiza RecopilaVideos."
        }
        return file
    }

    /**
     * Estado con el que se restaura un vídeo. Sin archivo local, un vídeo que no estaba en
     * YouTube queda "Pendiente de importación"; uno con ID de YouTube conserva su estado.
     */
    fun statusForImported(v: BackupVideo): UploadStatus {
        if (v.youtubeVideoId == null) return UploadStatus.PENDING_IMPORT
        return when (val s = UploadStatus.fromName(v.uploadStatus)) {
            UploadStatus.UPLOADED, UploadStatus.PROCESSING, UploadStatus.ERROR -> s
            else -> UploadStatus.PROCESSING
        }
    }
}
