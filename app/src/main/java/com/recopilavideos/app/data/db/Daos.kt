package com.recopilavideos.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface VideoDao {
    @Transaction
    @Query("SELECT * FROM videos ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<VideoWithDetails>>

    @Transaction
    @Query("SELECT * FROM videos WHERE id = :id")
    fun observeDetails(id: Long): Flow<VideoWithDetails?>

    @Transaction
    @Query("SELECT * FROM videos WHERE id = :id")
    suspend fun getDetails(id: Long): VideoWithDetails?

    @Transaction
    @Query("SELECT * FROM videos ORDER BY addedAt ASC")
    suspend fun getAllDetails(): List<VideoWithDetails>

    @Query("SELECT * FROM videos WHERE id = :id")
    suspend fun getById(id: Long): VideoEntity?

    @Query("SELECT * FROM videos WHERE originalUrl = :url LIMIT 1")
    suspend fun findByOriginalUrl(url: String): VideoEntity?

    @Query("SELECT * FROM videos WHERE youtubeVideoId = :youtubeId LIMIT 1")
    suspend fun findByYoutubeId(youtubeId: String): VideoEntity?

    @Query(
        "SELECT * FROM videos WHERE fileFingerprint = :fingerprint AND id != :excludeId " +
            "AND youtubeVideoId IS NOT NULL LIMIT 1"
    )
    suspend fun findUploadedByFingerprint(fingerprint: String, excludeId: Long): VideoEntity?

    @Query("SELECT * FROM videos WHERE fileFingerprint = :fingerprint LIMIT 1")
    suspend fun findByFingerprint(fingerprint: String): VideoEntity?

    @Query("SELECT * FROM videos WHERE title = :title AND addedAt = :addedAt LIMIT 1")
    suspend fun findByTitleAndAddedAt(title: String, addedAt: Long): VideoEntity?

    @Query("SELECT * FROM videos WHERE uploadStatus IN (:statuses)")
    suspend fun getByStatuses(statuses: List<String>): List<VideoEntity>

    @Query("SELECT * FROM videos WHERE tempFilePath IS NOT NULL")
    suspend fun getWithTempFiles(): List<VideoEntity>

    @Query(
        "SELECT tempFilePath FROM videos WHERE tempFilePath IS NOT NULL " +
            "UNION SELECT localThumbnailPath FROM videos WHERE localThumbnailPath IS NOT NULL"
    )
    suspend fun referencedPaths(): List<String>

    @Insert
    suspend fun insert(video: VideoEntity): Long

    @Update
    suspend fun update(video: VideoEntity)

    @Query("DELETE FROM videos WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE videos SET favorite = :favorite, updatedAt = :now WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean, now: Long)

    @Query(
        "UPDATE videos SET uploadedBytes = :bytes, uploadSpeedBps = :speed, updatedAt = :now WHERE id = :id"
    )
    suspend fun updateProgress(id: Long, bytes: Long, speed: Long, now: Long)
}

@Dao
interface CategoryDao {
    @Transaction
    @Query("SELECT * FROM categories ORDER BY position, name COLLATE NOCASE")
    fun observeAll(): Flow<List<CategoryWithSubcategories>>

    @Transaction
    @Query("SELECT * FROM categories ORDER BY position, name COLLATE NOCASE")
    suspend fun getAll(): List<CategoryWithSubcategories>

    @Query("SELECT * FROM categories WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun findCategoryByName(name: String): CategoryEntity?

    @Query("SELECT * FROM subcategories WHERE categoryId = :categoryId AND name = :name COLLATE NOCASE LIMIT 1")
    suspend fun findSubcategoryByName(categoryId: Long, name: String): SubcategoryEntity?

    @Query("SELECT COALESCE(MAX(position), 0) FROM categories")
    suspend fun maxCategoryPosition(): Int

    @Query("SELECT COALESCE(MAX(position), 0) FROM subcategories WHERE categoryId = :categoryId")
    suspend fun maxSubcategoryPosition(categoryId: Long): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCategory(category: CategoryEntity): Long

    @Update
    suspend fun updateCategory(category: CategoryEntity)

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun deleteCategory(id: Long)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSubcategory(sub: SubcategoryEntity): Long

    @Update
    suspend fun updateSubcategory(sub: SubcategoryEntity)

    @Query("DELETE FROM subcategories WHERE id = :id")
    suspend fun deleteSubcategory(id: Long)

    @Query("SELECT COUNT(*) FROM videos WHERE categoryId = :categoryId")
    suspend fun countVideosInCategory(categoryId: Long): Int

    @Query("SELECT COUNT(*) FROM videos WHERE subcategoryId = :subId")
    suspend fun countVideosInSubcategory(subId: Long): Int
}

@Dao
interface HashtagDao {
    @Query(
        "SELECT h.id AS id, h.name AS name, COUNT(vh.videoId) AS count FROM hashtags h " +
            "LEFT JOIN video_hashtags vh ON vh.hashtagId = h.id GROUP BY h.id ORDER BY h.name"
    )
    fun observeWithCount(): Flow<List<HashtagWithCount>>

    @Query("SELECT * FROM hashtags ORDER BY name")
    suspend fun getAll(): List<HashtagEntity>

    @Query("SELECT * FROM hashtags WHERE name = :name LIMIT 1")
    suspend fun findByName(name: String): HashtagEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(tag: HashtagEntity): Long

    @Update
    suspend fun update(tag: HashtagEntity)

    @Query("DELETE FROM hashtags WHERE id = :id")
    suspend fun delete(id: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addToVideo(ref: VideoHashtagCrossRef)

    @Query("DELETE FROM video_hashtags WHERE videoId = :videoId")
    suspend fun clearForVideo(videoId: Long)

    @Query("UPDATE OR IGNORE video_hashtags SET hashtagId = :toId WHERE hashtagId = :fromId")
    suspend fun reassign(fromId: Long, toId: Long)
}
