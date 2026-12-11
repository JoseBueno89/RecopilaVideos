package com.recopilavideos.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.room.withTransaction
import com.recopilavideos.app.data.db.AppDatabase
import com.recopilavideos.app.data.db.CategoryEntity
import com.recopilavideos.app.data.db.CategoryWithSubcategories
import com.recopilavideos.app.data.db.HashtagEntity
import com.recopilavideos.app.data.db.HashtagWithCount
import com.recopilavideos.app.data.db.SubcategoryEntity
import com.recopilavideos.app.data.db.VideoEntity
import com.recopilavideos.app.data.db.VideoHashtagCrossRef
import com.recopilavideos.app.data.db.VideoWithDetails
import com.recopilavideos.app.data.model.Platform
import com.recopilavideos.app.data.model.UploadStatus
import com.recopilavideos.app.data.prefs.SecureConnectionStore
import com.recopilavideos.app.data.prefs.SettingsStore
import com.recopilavideos.app.domain.Hashtags
import com.recopilavideos.app.importer.ImportedFile
import com.recopilavideos.app.importer.VideoImporter
import com.recopilavideos.app.work.UploadScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.io.File

/** Datos editables de un vídeo (pantalla de alta/edición). */
data class VideoDraft(
    val id: Long? = null,
    val originalUrl: String? = null,
    val platform: Platform,
    val title: String,
    val notes: String = "",
    val thumbnailUrl: String? = null,
    val localThumbnailPath: String? = null,
    val customThumbnail: Boolean = false,
    val categoryId: Long? = null,
    val subcategoryId: Long? = null,
    val hashtags: List<String> = emptyList(),
    val favorite: Boolean = false,
    val acquisitionNote: String? = null,
)

class LibraryRepository(
    private val context: Context,
    private val db: AppDatabase,
    private val importer: VideoImporter,
    private val scheduler: UploadScheduler,
    private val settings: SettingsStore,
    private val connection: SecureConnectionStore,
    private val appScope: CoroutineScope,
) {
    private val videoDao = db.videoDao()
    private val categoryDao = db.categoryDao()
    private val hashtagDao = db.hashtagDao()

    // ------------------------------------------------------------------ lectura

    fun observeVideos(): Flow<List<VideoWithDetails>> = videoDao.observeAll()
    fun observeVideo(id: Long): Flow<VideoWithDetails?> = videoDao.observeDetails(id)
    fun observeCategories(): Flow<List<CategoryWithSubcategories>> = categoryDao.observeAll()
    fun observeHashtags(): Flow<List<HashtagWithCount>> = hashtagDao.observeWithCount()
    suspend fun getVideo(id: Long): VideoWithDetails? = videoDao.getDetails(id)
    suspend fun findByOriginalUrl(url: String): VideoEntity? = videoDao.findByOriginalUrl(url)
    suspend fun findUploadedByFingerprint(fp: String, excludeId: Long): VideoEntity? =
        videoDao.findUploadedByFingerprint(fp, excludeId)
    suspend fun videosWithTempFiles(): List<VideoEntity> = videoDao.getWithTempFiles()
    suspend fun allReferencedPaths(): Set<String> = videoDao.referencedPaths().toSet()

    // ------------------------------------------------------------------ vídeos

    suspend fun saveVideo(draft: VideoDraft): Long = db.withTransaction {
        val now = System.currentTimeMillis()
        val id = if (draft.id == null) {
            videoDao.insert(
                VideoEntity(
                    originalUrl = draft.originalUrl,
                    platform = draft.platform,
                    title = draft.title.trim(),
                    notes = draft.notes,
                    thumbnailUrl = draft.thumbnailUrl,
                    localThumbnailPath = draft.localThumbnailPath,
                    customThumbnail = draft.customThumbnail,
                    categoryId = draft.categoryId,
                    subcategoryId = draft.subcategoryId,
                    addedAt = now,
                    favorite = draft.favorite,
                    uploadStatus = UploadStatus.PENDING_IMPORT,
                    acquisitionNote = draft.acquisitionNote,
                    updatedAt = now,
                )
            )
        } else {
            val existing = videoDao.getById(draft.id) ?: error("El vídeo ya no existe")
            if (existing.localThumbnailPath != null && existing.localThumbnailPath != draft.localThumbnailPath) {
                importer.deleteAppFile(existing.localThumbnailPath)
            }
            val thumbChanged = existing.localThumbnailPath != draft.localThumbnailPath
            videoDao.update(
                existing.copy(
                    originalUrl = draft.originalUrl,
                    platform = draft.platform,
                    title = draft.title.trim(),
                    notes = draft.notes,
                    thumbnailUrl = draft.thumbnailUrl,
                    localThumbnailPath = draft.localThumbnailPath,
                    customThumbnail = draft.customThumbnail,
                    categoryId = draft.categoryId,
                    subcategoryId = draft.subcategoryId,
                    favorite = draft.favorite,
                    acquisitionNote = draft.acquisitionNote ?: existing.acquisitionNote,
                    youtubeThumbnailStatus = if (thumbChanged) null else existing.youtubeThumbnailStatus,
                    updatedAt = now,
                )
            )
            draft.id
        }
        setHashtagsInternal(id, draft.hashtags)
        id
    }

    private suspend fun setHashtagsInternal(videoId: Long, names: List<String>) {
        hashtagDao.clearForVideo(videoId)
        names.mapNotNull { Hashtags.normalize(it) }.distinct().forEach { name ->
            val tagId = hashtagDao.findByName(name)?.id ?: hashtagDao.insert(HashtagEntity(name = name))
            hashtagDao.addToVideo(VideoHashtagCrossRef(videoId, tagId))
        }
    }

    suspend fun setFavorite(id: Long, favorite: Boolean) =
        videoDao.setFavorite(id, favorite, System.currentTimeMillis())

    /**
     * Elimina el vídeo de la biblioteca local (y sus copias temporales dentro de la app).
     * No borra nada de YouTube ni archivos originales del usuario.
     */
    suspend fun deleteVideo(id: Long) {
        val v = videoDao.getById(id) ?: return
        scheduler.cancelAll(id)
        importer.deleteAppFile(v.tempFilePath)
        importer.deleteAppFile(v.localThumbnailPath)
        videoDao.delete(id)
    }

    /** Copia el archivo elegido por el usuario y, si procede, programa la subida. */
    fun startImportFromUri(videoId: Long, uri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        appScope.launch {
            runImport(videoId) { importer.importFromUri(uri) }
        }
    }

    /** Descarga un archivo de vídeo público de un enlace directo. */
    fun startDirectDownload(videoId: Long, url: String) {
        appScope.launch { runImport(videoId) { importer.downloadDirect(url) } }
    }

    private suspend fun runImport(videoId: Long, block: suspend () -> ImportedFile) {
        updateVideo(videoId) { it.copy(uploadStatus = UploadStatus.PREPARING, lastError = null) }
        try {
            val file = block()
            val v = videoDao.getById(videoId)
            if (v == null) {
                importer.deleteAppFile(file.path)
                importer.deleteAppFile(file.thumbnailPath)
                return
            }
            // Si ya había una copia temporal distinta, se sustituye.
            if (v.tempFilePath != null && v.tempFilePath != file.path) importer.deleteAppFile(v.tempFilePath)
            val keepThumb = v.customThumbnail || v.localThumbnailPath != null || v.thumbnailUrl != null
            if (keepThumb) importer.deleteAppFile(file.thumbnailPath)
            val newStatus = if (v.youtubeVideoId != null) v.uploadStatus else UploadStatus.PENDING_UPLOAD
            updateVideo(videoId) {
                it.copy(
                    tempFilePath = file.path,
                    sourceFileName = file.displayName,
                    fileSizeBytes = file.sizeBytes,
                    mimeType = file.mimeType,
                    fileFingerprint = file.fingerprint,
                    localThumbnailPath = if (keepThumb) it.localThumbnailPath else file.thumbnailPath,
                    title = it.title.ifBlank {
                        file.suggestedTitle ?: "Vídeo importado el ${
                            java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale("es", "ES")).format(java.util.Date())
                        }"
                    },
                    uploadStatus = newStatus,
                    uploadSessionUri = null,
                    uploadedBytes = 0,
                    lastError = null,
                )
            }
            if (v.youtubeVideoId == null && settings.current.autoUpload && connection.current.isConfigured) {
                scheduler.enqueueUpload(videoId)
            }
        } catch (e: Exception) {
            updateVideo(videoId) {
                it.copy(
                    title = it.title.ifBlank { "Vídeo sin título" },
                    uploadStatus = if (it.tempFilePath != null) UploadStatus.PENDING_UPLOAD else UploadStatus.PENDING_IMPORT,
                    lastError = "No se pudo importar el archivo: ${e.message ?: e.javaClass.simpleName}"
                )
            }
        }
    }

    suspend fun findByYoutubeId(youtubeId: String): VideoEntity? = videoDao.findByYoutubeId(youtubeId)

    /**
     * Vincula una ficha con un vídeo que YA está en el canal de YouTube: no se sube nada.
     * Se programa una verificación para obtener el estado de procesamiento real.
     */
    suspend fun linkChannelVideo(videoId: Long, cv: com.recopilavideos.app.youtube.ChannelVideo) {
        val published = cv.publishedAt?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() }
        updateVideo(videoId) {
            it.copy(
                youtubeVideoId = cv.id,
                youtubeUrl = "https://www.youtube.com/watch?v=${cv.id}",
                channelId = cv.channelId ?: connection.current.channelId,
                privacyStatus = cv.privacyStatus,
                uploadedAt = published ?: System.currentTimeMillis(),
                uploadStatus = UploadStatus.UPLOADED,
                linkedFromChannel = true,
                uploadSessionUri = null,
                lastError = null,
                thumbnailUrl = it.thumbnailUrl ?: cv.thumbnailUrl,
            )
        }
        scheduler.enqueueVerify(videoId, attempt = 0, delayMinutes = 0)
    }

    /** Solicita (o reintenta) la subida a YouTube de un vídeo con archivo. */
    suspend fun requestUpload(videoId: Long) {
        val v = videoDao.getById(videoId) ?: return
        if (v.youtubeVideoId != null) {
            scheduler.enqueueVerify(videoId, attempt = 0, delayMinutes = 0)
            return
        }
        if (v.tempFilePath == null || !File(v.tempFilePath).exists()) {
            updateVideo(videoId) {
                it.copy(uploadStatus = UploadStatus.PENDING_IMPORT, tempFilePath = null,
                    lastError = "No hay archivo de vídeo: impórtalo antes de subirlo.")
            }
            return
        }
        updateVideo(videoId) { it.copy(uploadStatus = UploadStatus.PENDING_UPLOAD, lastError = null) }
        scheduler.enqueueUpload(videoId, replace = true)
    }

    /** Detiene la subida en curso; la sesión reanudable se conserva para continuar después. */
    suspend fun cancelUpload(videoId: Long) {
        scheduler.cancelUpload(videoId)
        updateVideo(videoId) {
            if (it.uploadStatus == UploadStatus.UPLOADING || it.uploadStatus == UploadStatus.PENDING_UPLOAD)
                it.copy(uploadStatus = UploadStatus.PENDING_UPLOAD, uploadSpeedBps = 0, lastError = "Subida pausada por el usuario.")
            else it
        }
    }

    /** Reprograma lo que quedó bloqueado por falta de autorización. */
    suspend fun resumeAfterAuthorization() {
        videoDao.getByStatuses(listOf(UploadStatus.REQUIRES_AUTH.name)).forEach { v ->
            if (v.youtubeVideoId != null) {
                updateVideo(v.id) { it.copy(uploadStatus = UploadStatus.PROCESSING, lastError = null) }
                scheduler.enqueueVerify(v.id, 0, 0)
            } else if (v.tempFilePath != null) {
                updateVideo(v.id) { it.copy(uploadStatus = UploadStatus.PENDING_UPLOAD, lastError = null) }
                scheduler.enqueueUpload(v.id, replace = true)
            } else {
                updateVideo(v.id) { it.copy(uploadStatus = UploadStatus.PENDING_IMPORT, lastError = null) }
            }
        }
    }

    /** Programa la subida de los vídeos con archivo pendientes (p. ej. tras completar la configuración). */
    suspend fun enqueuePendingUploads() {
        videoDao.getByStatuses(listOf(UploadStatus.PENDING_UPLOAD.name)).forEach { v ->
            if (v.tempFilePath != null && v.youtubeVideoId == null) scheduler.enqueueUpload(v.id)
        }
    }

    /** Elimina la copia temporal del vídeo (solo la copia interna de la app). */
    suspend fun deleteTempFile(videoId: Long): Boolean {
        val v = videoDao.getById(videoId) ?: return false
        val ok = importer.deleteAppFile(v.tempFilePath)
        updateVideo(videoId) {
            it.copy(
                tempFilePath = null,
                uploadSessionUri = if (it.youtubeVideoId == null) null else it.uploadSessionUri,
                uploadStatus = if (it.youtubeVideoId == null) UploadStatus.PENDING_IMPORT else it.uploadStatus,
            )
        }
        return ok
    }

    suspend fun setCustomThumbnailPath(videoId: Long, path: String) {
        val v = videoDao.getById(videoId) ?: run { importer.deleteAppFile(path); return }
        importer.deleteAppFile(v.localThumbnailPath)
        updateVideo(videoId) {
            it.copy(localThumbnailPath = path, customThumbnail = true, youtubeThumbnailStatus = null)
        }
    }

    suspend fun restoreAutomaticThumbnail(videoId: Long) {
        val v = videoDao.getById(videoId) ?: return
        importer.deleteAppFile(v.localThumbnailPath)
        val frame = v.tempFilePath?.let { p -> File(p).takeIf { it.exists() }?.let { importer.extractFrame(it) } }
        updateVideo(videoId) {
            it.copy(localThumbnailPath = frame, customThumbnail = false, youtubeThumbnailStatus = null)
        }
    }

    suspend fun updateVideo(id: Long, transform: (VideoEntity) -> VideoEntity) {
        db.withTransaction {
            val v = videoDao.getById(id) ?: return@withTransaction
            videoDao.update(transform(v).copy(updatedAt = System.currentTimeMillis()))
        }
    }

    // -------------------------------------------------------------- categorías

    suspend fun addCategory(name: String): Result<Long> = runCatching {
        val clean = name.trim()
        require(clean.isNotEmpty()) { "El nombre no puede estar vacío." }
        require(categoryDao.findCategoryByName(clean) == null) { "Ya existe una categoría con ese nombre." }
        categoryDao.insertCategory(CategoryEntity(name = clean, position = categoryDao.maxCategoryPosition() + 1))
    }

    suspend fun renameCategory(category: CategoryEntity, name: String): Result<Unit> = runCatching {
        val clean = name.trim()
        require(clean.isNotEmpty()) { "El nombre no puede estar vacío." }
        val other = categoryDao.findCategoryByName(clean)
        require(other == null || other.id == category.id) { "Ya existe una categoría con ese nombre." }
        categoryDao.updateCategory(category.copy(name = clean))
    }

    suspend fun setCategoryYoutubeId(category: CategoryEntity, youtubeCategoryId: String) =
        categoryDao.updateCategory(category.copy(youtubeCategoryId = youtubeCategoryId))

    suspend fun deleteCategory(id: Long) = categoryDao.deleteCategory(id)
    suspend fun countVideosInCategory(id: Long) = categoryDao.countVideosInCategory(id)
    suspend fun countVideosInSubcategory(id: Long) = categoryDao.countVideosInSubcategory(id)

    suspend fun addSubcategory(categoryId: Long, name: String): Result<Long> = runCatching {
        val clean = name.trim()
        require(clean.isNotEmpty()) { "El nombre no puede estar vacío." }
        require(categoryDao.findSubcategoryByName(categoryId, clean) == null) { "Ya existe esa subcategoría." }
        categoryDao.insertSubcategory(
            SubcategoryEntity(categoryId = categoryId, name = clean, position = categoryDao.maxSubcategoryPosition(categoryId) + 1)
        )
    }

    suspend fun renameSubcategory(sub: SubcategoryEntity, name: String): Result<Unit> = runCatching {
        val clean = name.trim()
        require(clean.isNotEmpty()) { "El nombre no puede estar vacío." }
        val other = categoryDao.findSubcategoryByName(sub.categoryId, clean)
        require(other == null || other.id == sub.id) { "Ya existe esa subcategoría." }
        categoryDao.updateSubcategory(sub.copy(name = clean))
    }

    suspend fun deleteSubcategory(id: Long) = categoryDao.deleteSubcategory(id)

    // ---------------------------------------------------------------- hashtags

    suspend fun createHashtag(raw: String): Result<Long> = runCatching {
        val name = Hashtags.normalize(raw) ?: throw IllegalArgumentException("Hashtag no válido.")
        require(hashtagDao.findByName(name) == null) { "El hashtag #$name ya existe." }
        hashtagDao.insert(HashtagEntity(name = name))
    }

    /** Renombra un hashtag; si el nuevo nombre ya existe, fusiona ambos. */
    suspend fun renameHashtag(id: Long, raw: String): Result<Unit> = runCatching {
        val name = Hashtags.normalize(raw) ?: throw IllegalArgumentException("Hashtag no válido.")
        db.withTransaction {
            val existing = hashtagDao.findByName(name)
            if (existing != null && existing.id != id) {
                hashtagDao.reassign(id, existing.id)
                hashtagDao.delete(id)
            } else {
                hashtagDao.update(HashtagEntity(id = id, name = name))
            }
        }
    }

    suspend fun deleteHashtag(id: Long) = hashtagDao.delete(id)
}
