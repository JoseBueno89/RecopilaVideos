package com.recopilavideos.app.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.recopilavideos.app.BuildConfig
import com.recopilavideos.app.data.db.AppDatabase
import com.recopilavideos.app.data.db.CategoryEntity
import com.recopilavideos.app.data.db.HashtagEntity
import com.recopilavideos.app.data.db.SubcategoryEntity
import com.recopilavideos.app.data.db.VideoEntity
import com.recopilavideos.app.data.db.VideoHashtagCrossRef
import com.recopilavideos.app.data.model.Platform
import com.recopilavideos.app.domain.Hashtags
import com.recopilavideos.app.domain.PendingLinksCsv
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BackupManager(
    private val context: Context,
    private val db: AppDatabase,
) {
    val backupsDir: File get() = File(context.filesDir, "backups").apply { mkdirs() }

    suspend fun buildBackup(): BackupFile = withContext(Dispatchers.IO) {
        val categories = db.categoryDao().getAll()
        val videos = db.videoDao().getAllDetails()
        BackupFile(
            exportedAt = System.currentTimeMillis(),
            appVersion = BuildConfig.VERSION_NAME,
            categories = categories.map { c ->
                BackupCategory(c.category.name, c.category.youtubeCategoryId, c.subcategories.sortedBy { it.position }.map { it.name })
            },
            hashtags = db.hashtagDao().getAll().map { it.name },
            videos = videos.map { d ->
                val v = d.video
                BackupVideo(
                    originalUrl = v.originalUrl,
                    platform = v.platform.name,
                    title = v.title,
                    notes = v.notes,
                    thumbnailUrl = v.thumbnailUrl,
                    category = d.category?.name,
                    subcategory = d.subcategory?.name,
                    hashtags = d.hashtags.map { it.name },
                    addedAt = v.addedAt,
                    favorite = v.favorite,
                    uploadStatus = v.uploadStatus.name,
                    youtubeVideoId = v.youtubeVideoId,
                    youtubeUrl = v.youtubeUrl,
                    channelId = v.channelId,
                    privacyStatus = v.privacyStatus,
                    processingStatus = v.processingStatus,
                    uploadedAt = v.uploadedAt,
                    fileFingerprint = v.fileFingerprint,
                    acquisitionNote = v.acquisitionNote,
                    linkedFromChannel = v.linkedFromChannel,
                )
            }
        )
    }

    suspend fun exportTo(uri: Uri): Int = withContext(Dispatchers.IO) {
        val backup = buildBackup()
        context.contentResolver.openOutputStream(uri, "wt")?.use {
            it.write(BackupCodec.encode(backup).toByteArray(Charsets.UTF_8))
        } ?: throw IOException("No se pudo escribir el archivo.")
        backup.videos.size
    }

    /** Exporta en CSV los vídeos que solo tienen el enlace (sin archivo ni vídeo en YouTube). */
    suspend fun exportPendingLinks(uri: Uri): Int = withContext(Dispatchers.IO) {
        val rows = PendingLinksCsv.select(db.videoDao().getAllDetails())
        context.contentResolver.openOutputStream(uri, "wt")?.use {
            it.write(PendingLinksCsv.build(rows).toByteArray(Charsets.UTF_8))
        } ?: throw IOException("No se pudo escribir el archivo.")
        rows.size
    }

    suspend fun createInternalBackup(): File = withContext(Dispatchers.IO) {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val file = File(backupsDir, "recopilavideos-$stamp.json")
        file.writeText(BackupCodec.encode(buildBackup()), Charsets.UTF_8)
        file
    }

    fun listInternalBackups(): List<File> =
        backupsDir.listFiles { f -> f.isFile && f.name.endsWith(".json") }?.sortedByDescending { it.lastModified() }
            ?: emptyList()

    fun deleteInternalBackup(file: File): Boolean =
        file.canonicalFile.parentFile == backupsDir.canonicalFile && file.delete()

    suspend fun importFrom(uri: Uri): ImportReport = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: throw IOException("No se pudo leer el archivo.")
        importJson(text)
    }

    suspend fun restoreInternal(file: File): ImportReport = withContext(Dispatchers.IO) {
        importJson(file.readText(Charsets.UTF_8))
    }

    /** Importa una copia combinándola con la biblioteca actual, sin crear duplicados. */
    suspend fun importJson(text: String): ImportReport {
        val backup = BackupCodec.decode(text)
        val videoDao = db.videoDao()
        val categoryDao = db.categoryDao()
        val hashtagDao = db.hashtagDao()
        var added = 0
        var merged = 0
        var skipped = 0
        var categoriesAdded = 0

        db.withTransaction {
            // Categorías y subcategorías (por nombre).
            for (bc in backup.categories) {
                var cat = categoryDao.findCategoryByName(bc.name)
                if (cat == null) {
                    val id = categoryDao.insertCategory(
                        CategoryEntity(name = bc.name, youtubeCategoryId = bc.youtubeCategoryId,
                            position = categoryDao.maxCategoryPosition() + 1)
                    )
                    cat = CategoryEntity(id, bc.name, bc.youtubeCategoryId)
                    categoriesAdded++
                }
                bc.subcategories.forEach { sub ->
                    if (categoryDao.findSubcategoryByName(cat.id, sub) == null) {
                        categoryDao.insertSubcategory(
                            SubcategoryEntity(categoryId = cat.id, name = sub, position = categoryDao.maxSubcategoryPosition(cat.id) + 1)
                        )
                    }
                }
            }
            backup.hashtags.mapNotNull { Hashtags.normalize(it) }.forEach { name ->
                if (hashtagDao.findByName(name) == null) hashtagDao.insert(HashtagEntity(name = name))
            }

            for (bv in backup.videos) {
                val category = bv.category?.let { categoryDao.findCategoryByName(it) }
                val sub = if (category != null) bv.subcategory?.let { categoryDao.findSubcategoryByName(category.id, it) } else null
                // Claves de deduplicación, de más a menos fiable: ID de YouTube, URL original,
                // huella del archivo y, para vídeos sin ninguna de ellas, título + fecha de incorporación.
                val existing = bv.youtubeVideoId?.let { videoDao.findByYoutubeId(it) }
                    ?: bv.originalUrl?.let { videoDao.findByOriginalUrl(it) }
                    ?: bv.fileFingerprint?.let { videoDao.findByFingerprint(it) }
                    ?: videoDao.findByTitleAndAddedAt(bv.title, bv.addedAt)
                val tagNames = bv.hashtags.mapNotNull { Hashtags.normalize(it) }.distinct()

                if (existing != null) {
                    var changed = false
                    var updated = existing
                    if (existing.youtubeVideoId == null && bv.youtubeVideoId != null) {
                        updated = updated.copy(
                            youtubeVideoId = bv.youtubeVideoId, youtubeUrl = bv.youtubeUrl,
                            channelId = bv.channelId, privacyStatus = bv.privacyStatus,
                            processingStatus = bv.processingStatus, uploadedAt = bv.uploadedAt,
                            uploadStatus = BackupCodec.statusForImported(bv),
                            linkedFromChannel = bv.linkedFromChannel,
                        )
                        changed = true
                    }
                    if (bv.favorite && !existing.favorite) { updated = updated.copy(favorite = true); changed = true }
                    if (existing.categoryId == null && category != null) {
                        updated = updated.copy(categoryId = category.id, subcategoryId = sub?.id); changed = true
                    }
                    if (existing.thumbnailUrl == null && bv.thumbnailUrl != null) {
                        updated = updated.copy(thumbnailUrl = bv.thumbnailUrl); changed = true
                    }
                    if (changed) videoDao.update(updated.copy(updatedAt = System.currentTimeMillis()))
                    val tagsAdded = addTags(existing.id, tagNames)
                    if (changed || tagsAdded) merged++ else skipped++
                } else {
                    val id = videoDao.insert(
                        VideoEntity(
                            originalUrl = bv.originalUrl,
                            platform = Platform.fromName(bv.platform),
                            title = bv.title,
                            notes = bv.notes,
                            thumbnailUrl = bv.thumbnailUrl,
                            categoryId = category?.id,
                            subcategoryId = sub?.id,
                            addedAt = bv.addedAt,
                            favorite = bv.favorite,
                            uploadStatus = BackupCodec.statusForImported(bv),
                            youtubeVideoId = bv.youtubeVideoId,
                            youtubeUrl = bv.youtubeUrl,
                            channelId = bv.channelId,
                            privacyStatus = bv.privacyStatus,
                            processingStatus = bv.processingStatus,
                            uploadedAt = bv.uploadedAt,
                            fileFingerprint = bv.fileFingerprint,
                            acquisitionNote = bv.acquisitionNote,
                            linkedFromChannel = bv.linkedFromChannel,
                            updatedAt = System.currentTimeMillis(),
                        )
                    )
                    addTags(id, tagNames)
                    added++
                }
            }
        }
        return ImportReport(added, merged, skipped, categoriesAdded)
    }

    private suspend fun addTags(videoId: Long, names: List<String>): Boolean {
        val dao = db.hashtagDao()
        val current = db.videoDao().getDetails(videoId)?.hashtags?.map { it.name }?.toSet() ?: emptySet()
        var added = false
        names.filter { it !in current }.forEach { name ->
            val tagId = dao.findByName(name)?.id ?: dao.insert(HashtagEntity(name = name))
            dao.addToVideo(VideoHashtagCrossRef(videoId, tagId))
            added = true
        }
        return added
    }
}
