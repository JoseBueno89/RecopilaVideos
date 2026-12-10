package com.recopilavideos.app.data.db

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.sqlite.db.SupportSQLiteDatabase
import com.recopilavideos.app.data.model.Platform
import com.recopilavideos.app.data.model.UploadStatus

class Converters {
    @TypeConverter fun platformToString(p: Platform): String = p.name
    @TypeConverter fun stringToPlatform(s: String): Platform = Platform.fromName(s)
    @TypeConverter fun statusToString(s: UploadStatus): String = s.name
    @TypeConverter fun stringToStatus(s: String): UploadStatus = UploadStatus.fromName(s)
}

@Database(
    entities = [
        VideoEntity::class,
        CategoryEntity::class,
        SubcategoryEntity::class,
        HashtagEntity::class,
        VideoHashtagCrossRef::class,
    ],
    version = 1,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun videoDao(): VideoDao
    abstract fun categoryDao(): CategoryDao
    abstract fun hashtagDao(): HashtagDao

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "recopilavideos.db")
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        seedCategories(db)
                    }
                })
                .build()

        /** Categorías y subcategorías iniciales (editables por el usuario). */
        val DEFAULT_CATEGORIES: List<Pair<String, List<String>>> = listOf(
            "Muebles" to listOf(
                "Mesas", "Escritorios", "Armarios", "Estanterías", "Cajoneras",
                "Muebles de cocina", "Muebles de baño", "Otros muebles"
            ),
            "Herramientas" to listOf(
                "Sierras", "Fresadoras", "Taladros", "Lijadoras", "Herramientas manuales",
                "Accesorios", "Herramientas caseras"
            ),
            "Técnicas de carpintería" to listOf(
                "Ensamblajes", "Cortes", "Uniones", "Encolado", "Acabados", "Barnizado", "Pintura"
            ),
            "Bricolaje y trucos" to listOf(
                "Trucos de carpintería", "Soluciones caseras", "Organización del taller",
                "Reparaciones", "Inventos"
            ),
            "Materiales" to listOf(
                "Madera maciza", "MDF", "Melamina", "Contrachapado", "Herrajes", "Otros materiales"
            ),
            "Proyectos" to listOf(
                "Proyectos completos", "Proyectos sencillos", "Ideas DIY", "Inspiración"
            ),
        )

        internal fun seedCategories(db: SupportSQLiteDatabase) {
            DEFAULT_CATEGORIES.forEachIndexed { index, (name, subs) ->
                val catValues = ContentValues().apply {
                    put("name", name)
                    put("youtubeCategoryId", "26")
                    put("position", index)
                }
                val catId = db.insert("categories", SQLiteDatabase.CONFLICT_IGNORE, catValues)
                if (catId > 0) {
                    subs.forEachIndexed { subIndex, sub ->
                        db.insert("subcategories", SQLiteDatabase.CONFLICT_IGNORE, ContentValues().apply {
                            put("categoryId", catId)
                            put("name", sub)
                            put("position", subIndex)
                        })
                    }
                }
            }
        }
    }
}
