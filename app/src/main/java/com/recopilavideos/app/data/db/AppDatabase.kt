package com.recopilavideos.app.data.db

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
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
    version = 3,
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
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()

        /**
         * v1 -> v2: se sustituyen las categorías iniciales por las nuevas (oficios). Los vídeos se
         * conservan y quedan sin categoría; sus hashtags, favoritos y datos de YouTube no cambian.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("UPDATE videos SET categoryId = NULL, subcategoryId = NULL")
                db.execSQL("DELETE FROM subcategories")
                db.execSQL("DELETE FROM categories")
                seedCategories(db)
            }
        }

        /** v2 -> v3: marca de vídeos vinculados a uno ya existente en el canal de YouTube. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE videos ADD COLUMN linkedFromChannel INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** Categorías iniciales (el usuario puede crear, renombrar y eliminar categorías y subcategorías). */
        val DEFAULT_CATEGORIES: List<Pair<String, List<String>>> = listOf(
            "Carpintería" to emptyList(),
            "Electricidad" to emptyList(),
            "Pladur" to emptyList(),
            "Pintura" to emptyList(),
            "Alicatado" to emptyList(),
            "Soldadura" to emptyList(),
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
