package com.recopilavideos.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Junction
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.recopilavideos.app.data.model.Platform
import com.recopilavideos.app.data.model.UploadStatus

@Entity(
    tableName = "categories",
    indices = [Index(value = ["name"], unique = true)]
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Categoría de YouTube (snippet.categoryId). 26 = "Consejos y estilo" (Howto & Style). */
    val youtubeCategoryId: String = "26",
    val position: Int = 0,
)

@Entity(
    tableName = "subcategories",
    foreignKeys = [ForeignKey(
        entity = CategoryEntity::class,
        parentColumns = ["id"],
        childColumns = ["categoryId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index(value = ["categoryId", "name"], unique = true)]
)
data class SubcategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val categoryId: Long,
    val name: String,
    val position: Int = 0,
)

@Entity(
    tableName = "hashtags",
    indices = [Index(value = ["name"], unique = true)]
)
data class HashtagEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Siempre normalizado: minúsculas y sin '#'. */
    val name: String,
)

@Entity(
    tableName = "videos",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = SubcategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["subcategoryId"],
            onDelete = ForeignKey.SET_NULL
        ),
    ],
    indices = [
        Index("originalUrl"),
        Index("youtubeVideoId"),
        Index("categoryId"),
        Index("subcategoryId"),
        Index("fileFingerprint"),
    ]
)
data class VideoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** URL original normalizada (null si el vídeo se importó desde un archivo sin enlace). */
    val originalUrl: String? = null,
    val platform: Platform,
    val title: String,
    val notes: String = "",
    val thumbnailUrl: String? = null,
    val localThumbnailPath: String? = null,
    /** true si el usuario eligió la miniatura manualmente. */
    val customThumbnail: Boolean = false,
    /** Copia temporal del vídeo dentro del almacenamiento de la app (nunca el original del usuario). */
    val tempFilePath: String? = null,
    val sourceFileName: String? = null,
    val fileSizeBytes: Long? = null,
    val mimeType: String? = null,
    /** Huella del contenido para evitar subir dos veces el mismo archivo. */
    val fileFingerprint: String? = null,
    /** Motivo por el que no se pudo obtener el archivo automáticamente. */
    val acquisitionNote: String? = null,
    val categoryId: Long? = null,
    val subcategoryId: Long? = null,
    val addedAt: Long,
    val favorite: Boolean = false,
    val uploadStatus: UploadStatus,
    val youtubeVideoId: String? = null,
    val youtubeUrl: String? = null,
    /** Canal de destino verificado mediante la API. */
    val channelId: String? = null,
    val privacyStatus: String? = null,
    val processingStatus: String? = null,
    val uploadedAt: Long? = null,
    // --- Gestión de reintentos / subida reanudable ---
    val uploadSessionUri: String? = null,
    val uploadSessionCreatedAt: Long? = null,
    val uploadedBytes: Long = 0,
    val uploadSpeedBps: Long = 0,
    val retryCount: Int = 0,
    val lastError: String? = null,
    val lastAttemptAt: Long? = null,
    /** Resultado de thumbnails.set (null = no intentado). */
    val youtubeThumbnailStatus: String? = null,
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
    /**
     * true si el vídeo se vinculó a uno que YA existía en el canal (no lo subió la app).
     * Su visibilidad la decide el usuario en YouTube: no se trata como error de privacidad.
     */
    @ColumnInfo(defaultValue = "0") val linkedFromChannel: Boolean = false,
)

@Entity(
    tableName = "video_hashtags",
    primaryKeys = ["videoId", "hashtagId"],
    foreignKeys = [
        ForeignKey(
            entity = VideoEntity::class,
            parentColumns = ["id"],
            childColumns = ["videoId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = HashtagEntity::class,
            parentColumns = ["id"],
            childColumns = ["hashtagId"],
            onDelete = ForeignKey.CASCADE
        ),
    ],
    indices = [Index("hashtagId")]
)
data class VideoHashtagCrossRef(
    val videoId: Long,
    val hashtagId: Long,
)

data class VideoWithDetails(
    @Embedded val video: VideoEntity,
    @Relation(parentColumn = "categoryId", entityColumn = "id")
    val category: CategoryEntity?,
    @Relation(parentColumn = "subcategoryId", entityColumn = "id")
    val subcategory: SubcategoryEntity?,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(
            value = VideoHashtagCrossRef::class,
            parentColumn = "videoId",
            entityColumn = "hashtagId"
        )
    )
    val hashtags: List<HashtagEntity>,
)

data class CategoryWithSubcategories(
    @Embedded val category: CategoryEntity,
    @Relation(parentColumn = "id", entityColumn = "categoryId")
    val subcategories: List<SubcategoryEntity>,
)

data class HashtagWithCount(
    val id: Long,
    val name: String,
    val count: Int,
)
