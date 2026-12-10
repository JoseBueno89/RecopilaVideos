package com.recopilavideos.app.data

import android.content.Context
import com.recopilavideos.app.data.model.UploadStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class StorageSummary(
    val tempVideosBytes: Long,
    val tempVideosCount: Int,
    val thumbnailsBytes: Long,
    val backupsBytes: Long,
    val databaseBytes: Long,
    val freeBytes: Long,
    /** Copias temporales de vídeos ya confirmados y procesados por YouTube. */
    val removableCount: Int,
    val removableBytes: Long,
)

/** Información y limpieza del almacenamiento interno de la app. */
class StorageManager(private val context: Context, private val repo: LibraryRepository) {

    suspend fun summary(): StorageSummary = withContext(Dispatchers.IO) {
        val withTemp = repo.videosWithTempFiles()
        val removable = withTemp.filter { it.uploadStatus == UploadStatus.UPLOADED && it.youtubeVideoId != null }
        StorageSummary(
            tempVideosBytes = dirSize(File(context.filesDir, "videos")),
            tempVideosCount = File(context.filesDir, "videos").listFiles()?.size ?: 0,
            thumbnailsBytes = dirSize(File(context.filesDir, "thumbnails")),
            backupsBytes = dirSize(File(context.filesDir, "backups")),
            databaseBytes = context.getDatabasePath("recopilavideos.db").length(),
            freeBytes = context.filesDir.usableSpace,
            removableCount = removable.size,
            removableBytes = removable.sumOf { v -> v.tempFilePath?.let { File(it).length() } ?: 0L },
        )
    }

    /** Elimina las copias temporales de los vídeos ya confirmados en YouTube. */
    suspend fun cleanConfirmedTempFiles(): Int = withContext(Dispatchers.IO) {
        var n = 0
        repo.videosWithTempFiles()
            .filter { it.uploadStatus == UploadStatus.UPLOADED && it.youtubeVideoId != null }
            .forEach { if (repo.deleteTempFile(it.id)) n++ }
        n
    }

    /** Elimina archivos de la carpeta interna que ya no pertenecen a ningún vídeo. */
    suspend fun cleanOrphans(): Int = withContext(Dispatchers.IO) {
        val referenced = repo.allReferencedPaths()
        var n = 0
        listOf("videos", "thumbnails").forEach { dir ->
            File(context.filesDir, dir).listFiles()?.forEach { f ->
                if (f.absolutePath !in referenced && System.currentTimeMillis() - f.lastModified() > 60 * 60 * 1000) {
                    if (f.delete()) n++
                }
            }
        }
        n
    }

    private fun dirSize(dir: File): Long = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
}
