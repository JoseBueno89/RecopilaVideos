package com.recopilavideos.app.importer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.recopilavideos.app.youtube.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.UUID
import kotlin.coroutines.coroutineContext

/** Recorte rectangular dentro de una imagen (en píxeles de la imagen). */
data class CropRect(val left: Int, val top: Int, val width: Int, val height: Int)

data class ImportedFile(
    val path: String,
    val displayName: String,
    val sizeBytes: Long,
    val mimeType: String,
    val fingerprint: String,
    val thumbnailPath: String?,
    /** Título sugerido: metadatos del vídeo o nombre de archivo legible (null si no hay ninguno). */
    val suggestedTitle: String? = null,
)

/**
 * Importa vídeos al almacenamiento privado de la app. Siempre trabaja sobre una COPIA:
 * el archivo original del usuario nunca se modifica ni se elimina.
 */
class VideoImporter(
    private val context: Context,
    private val client: OkHttpClient,
) {
    val videosDir: File get() = File(context.filesDir, "videos").apply { mkdirs() }
    val thumbsDir: File get() = File(context.filesDir, "thumbnails").apply { mkdirs() }

    suspend fun importFromUri(uri: Uri, onProgress: (Long, Long) -> Unit = { _, _ -> }): ImportedFile =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            var name: String? = null
            var size: Long = -1
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { c ->
                    if (c.moveToFirst()) {
                        val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val si = c.getColumnIndex(OpenableColumns.SIZE)
                        if (ni >= 0) name = c.getString(ni)
                        if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
                    }
                }
            val mime = resolver.getType(uri)
                ?: name?.substringAfterLast('.', "")?.let { MimeTypeMap.getSingleton().getMimeTypeFromExtension(it.lowercase()) }
                ?: "video/mp4"
            if (!mime.startsWith("video/")) throw IOException("El archivo seleccionado no es un vídeo ($mime).")
            ensureSpace(size)
            val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "mp4"
            val target = File(videosDir, "${UUID.randomUUID()}.$ext")
            try {
                resolver.openInputStream(uri)?.use { input -> copy(input, target, size, onProgress) }
                    ?: throw IOException("No se pudo abrir el archivo seleccionado.")
            } catch (e: Exception) {
                target.delete()
                throw e
            }
            finish(target, name ?: target.name, mime)
        }

    /** Descarga un archivo de vídeo servido públicamente mediante un enlace directo. */
    suspend fun downloadDirect(url: String, onProgress: (Long, Long) -> Unit = { _, _ -> }): ImportedFile =
        withContext(Dispatchers.IO) {
            val req = Request.Builder().url(url).header("User-Agent", "RecopilaVideos/1.0 (Android)").get().build()
            val resp = client.newCall(req).await()
            resp.use {
                if (!resp.isSuccessful) throw IOException("La descarga ha fallado (HTTP ${resp.code}).")
                val mime = resp.header("Content-Type")?.substringBefore(';')?.trim()?.lowercase()
                if (mime == null || !mime.startsWith("video/")) throw IOException("El enlace no devuelve un archivo de vídeo.")
                val length = resp.body?.contentLength() ?: -1
                ensureSpace(length)
                val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "mp4"
                val target = File(videosDir, "${UUID.randomUUID()}.$ext")
                try {
                    resp.body!!.byteStream().use { copy(it, target, length, onProgress) }
                } catch (e: Exception) {
                    target.delete()
                    throw e
                }
                val fileName = url.substringAfterLast('/').substringBefore('?').ifBlank { target.name }
                finish(target, fileName, mime)
            }
        }

    private suspend fun finish(file: File, displayName: String, mime: String): ImportedFile {
        if (file.length() == 0L) {
            file.delete()
            throw IOException("El archivo de vídeo está vacío.")
        }
        val fp = fingerprint(file)
        val thumb = runCatching { extractFrame(file) }.getOrNull()
        val embedded = runCatching {
            MediaMetadataRetriever().let { r ->
                try {
                    r.setDataSource(file.absolutePath)
                    r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                } finally {
                    r.release()
                }
            }
        }.getOrNull()?.trim()?.ifBlank { null }
        return ImportedFile(
            file.absolutePath, displayName, file.length(), mime, fp, thumb,
            suggestedTitle = embedded ?: readableName(displayName)
        )
    }

    private suspend fun copy(input: InputStream, target: File, total: Long, onProgress: (Long, Long) -> Unit) {
        FileOutputStream(target).use { out ->
            val buf = ByteArray(256 * 1024)
            var copied = 0L
            var lastReport = 0L
            while (true) {
                coroutineContext.ensureActive()
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                copied += n
                if (copied - lastReport > 2 * 1024 * 1024) {
                    onProgress(copied, total)
                    lastReport = copied
                }
            }
            out.fd.sync()
            onProgress(copied, total)
        }
    }

    private fun ensureSpace(size: Long) {
        if (size > 0 && context.filesDir.usableSpace < size + 200L * 1024 * 1024) {
            throw IOException("No hay espacio suficiente en el teléfono para importar el vídeo.")
        }
    }

    /** Fotograma del vídeo como miniatura automática (copia local en JPEG). */
    fun extractFrame(file: File): String? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            val atUs = if (duration > 4000) 2_000_000L else 0L
            val frame = retriever.getFrameAtTime(atUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return null
            saveJpeg(frame)
        } catch (e: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    /** Copia una imagen elegida por el usuario como miniatura (redimensionada y en JPEG ≤ 2 MB). */
    suspend fun saveThumbnailFromUri(uri: Uri): String = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IOException("No se pudo abrir la imagen.")
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: throw IOException("El archivo seleccionado no es una imagen válida.")
        saveJpeg(bmp)
    }

    /**
     * Carga una imagen de la galería para recortarla (orientación EXIF aplicada y reducida a un
     * máximo de 3000 px de lado para no agotar la memoria).
     */
    suspend fun loadImageForCrop(uri: Uri): Bitmap = withContext(Dispatchers.IO) {
        val maxSide = 3000
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                val ratio = maxOf(w, h).toFloat() / maxSide
                if (ratio > 1f) decoder.setTargetSize((w / ratio).toInt(), (h / ratio).toInt())
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: throw IOException("No se pudo abrir la imagen.")
        } ?: throw IOException("El archivo seleccionado no es una imagen válida.")
    }

    /**
     * Guarda la miniatura (opcionalmente recortada). Si el resultado es 16:9 se ajusta a
     * 1280×720, el tamaño recomendado por YouTube.
     */
    suspend fun saveThumbnail(source: Bitmap, crop: CropRect?): String =
        withContext(Dispatchers.Default) {
            val cropped = if (crop != null) {
                Bitmap.createBitmap(source, crop.left, crop.top, crop.width, crop.height)
            } else source
            val ratio = cropped.width.toFloat() / cropped.height
            val out = if (kotlin.math.abs(ratio - 16f / 9f) < 0.02f && cropped.width != RECOMMENDED_W) {
                Bitmap.createScaledBitmap(cropped, RECOMMENDED_W, RECOMMENDED_H, true)
            } else cropped
            withContext(Dispatchers.IO) { saveJpeg(out) }
        }

    /** Guarda una copia local de una miniatura remota. */
    suspend fun cacheRemoteThumbnail(url: String): String? = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).await().use { resp ->
                if (!resp.isSuccessful) return@use null
                val bytes = resp.body?.bytes() ?: return@use null
                if (bytes.size > 10 * 1024 * 1024) return@use null
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let { saveJpeg(it) }
            }
        } catch (e: IOException) {
            null
        }
    }

    private fun saveJpeg(source: Bitmap): String {
        val maxW = 1280
        val bmp = if (source.width > maxW) {
            Bitmap.createScaledBitmap(source, maxW, (source.height * maxW.toFloat() / source.width).toInt(), true)
        } else source
        val file = File(thumbsDir, "${UUID.randomUUID()}.jpg")
        var quality = 90
        do {
            FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, quality, it) }
            quality -= 15
        } while (file.length() > 2L * 1024 * 1024 && quality > 30)
        return file.absolutePath
    }

    /**
     * Elimina una copia temporal. Por seguridad, solo borra archivos que estén dentro de la
     * carpeta privada de la app: jamás un archivo original del usuario.
     */
    fun deleteAppFile(path: String?): Boolean {
        if (path == null) return false
        val f = File(path).canonicalFile
        val allowed = listOf(videosDir.canonicalFile, thumbsDir.canonicalFile)
        if (allowed.none { f.path.startsWith(it.path + File.separator) }) return false
        return f.delete()
    }

    companion object {
        const val RECOMMENDED_W = 1280
        const val RECOMMENDED_H = 720

        /**
         * true si la imagen debe encuadrarse: no tiene proporción 16:9 o supera el tamaño
         * recomendado por YouTube (1280×720).
         */
        fun needsCrop(width: Int, height: Int): Boolean {
            if (width <= 0 || height <= 0) return false
            val is169 = kotlin.math.abs(width.toFloat() / height - 16f / 9f) < 0.02f
            return !is169 || width > RECOMMENDED_W || height > RECOMMENDED_H
        }

        /**
         * Nombre de archivo apto como título. El Photo Picker y algunos proveedores devuelven
         * identificadores numéricos o UUID en lugar del nombre real: en ese caso devuelve null.
         */
        fun readableName(displayName: String?): String? {
            val base = displayName?.substringBeforeLast('.')?.trim().orEmpty()
            if (base.isEmpty()) return null
            if (base.all { it.isDigit() }) return null
            if (Regex("^[0-9a-fA-F-]{32,36}$").matches(base)) return null
            return base.replace('_', ' ')
        }

        /** SHA-256 de (tamaño + primer MiB + último MiB): rápido incluso con vídeos de varios GB. */
        fun fingerprint(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            val len = file.length()
            md.update(len.toString().toByteArray())
            RandomAccessFile(file, "r").use { raf ->
                val block = 1024 * 1024
                val head = ByteArray(minOf(block.toLong(), len).toInt())
                raf.readFully(head)
                md.update(head)
                if (len > block) {
                    val tailSize = minOf(block.toLong(), len - block).toInt()
                    raf.seek(len - tailSize)
                    val tail = ByteArray(tailSize)
                    raf.readFully(tail)
                    md.update(tail)
                }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
