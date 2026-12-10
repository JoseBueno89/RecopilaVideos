package com.recopilavideos.app.data.model

/** Plataforma de origen de un vídeo. */
enum class Platform(val label: String) {
    YOUTUBE("YouTube"),
    INSTAGRAM("Instagram"),
    TIKTOK("TikTok"),
    X("X (Twitter)"),
    LOCAL("Archivo del teléfono"),
    WEB("Enlace directo");

    companion object {
        fun fromName(name: String?): Platform =
            entries.firstOrNull { it.name == name } ?: WEB
    }
}

/** Estado de alojamiento del vídeo en YouTube. */
enum class UploadStatus(val label: String) {
    PENDING_IMPORT("Pendiente de importación"),
    PREPARING("Preparando vídeo"),
    PENDING_UPLOAD("Pendiente de subida"),
    UPLOADING("Subiendo a YouTube"),
    PROCESSING("Procesando en YouTube"),
    UPLOADED("Subido correctamente"),
    ERROR("Error de subida"),
    REQUIRES_AUTH("Requiere autorización");

    val isActive: Boolean get() = this == PREPARING || this == PENDING_UPLOAD || this == UPLOADING || this == PROCESSING

    companion object {
        fun fromName(name: String?): UploadStatus =
            entries.firstOrNull { it.name == name } ?: PENDING_IMPORT
    }
}

enum class SortOrder(val label: String) {
    DATE_DESC("Más recientes primero"),
    DATE_ASC("Más antiguos primero"),
    TITLE_ASC("Título (A-Z)"),
    TITLE_DESC("Título (Z-A)");
}
