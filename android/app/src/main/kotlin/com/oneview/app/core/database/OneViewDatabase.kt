package com.oneview.app.core.database

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "recent_documents")
data class RecentDocumentEntity(
    @PrimaryKey val uriString: String,
    val displayName: String,
    val extension: String,
    val mimeType: String,
    val categoryName: String,
    val sizeBytes: Long?,
    val lastOpenedMillis: Long,
    val isFavorite: Boolean = false,
    val lastPageIndex: Int = 0,
    val totalPages: Int = 1,
    val lastZoom: Float = 1f
)

@Dao
interface RecentDocumentDao {
    @Query("SELECT * FROM recent_documents ORDER BY lastOpenedMillis DESC")
    fun observeAll(): Flow<List<RecentDocumentEntity>>

    @Query("SELECT * FROM recent_documents WHERE isFavorite = 1 ORDER BY lastOpenedMillis DESC")
    fun observeFavorites(): Flow<List<RecentDocumentEntity>>

    @Query("SELECT * FROM recent_documents WHERE uriString = :uriString LIMIT 1")
    suspend fun getByUri(uriString: String): RecentDocumentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: RecentDocumentEntity)

    @Query("UPDATE recent_documents SET isFavorite = :favorite WHERE uriString = :uriString")
    suspend fun setFavorite(uriString: String, favorite: Boolean)

    @Query("UPDATE recent_documents SET lastPageIndex = :page, totalPages = :total, lastZoom = :zoom WHERE uriString = :uriString")
    suspend fun updateReadingPosition(uriString: String, page: Int, total: Int, zoom: Float)

    @Query("DELETE FROM recent_documents WHERE uriString = :uriString")
    suspend fun deleteByUri(uriString: String)

    @Query("DELETE FROM recent_documents")
    suspend fun clearAll()
}

@Database(
    entities = [RecentDocumentEntity::class],
    version = 1,
    exportSchema = false
)
abstract class OneViewDatabase : RoomDatabase() {
    abstract fun recentDocumentDao(): RecentDocumentDao

    companion object {
        @Volatile
        private var instance: OneViewDatabase? = null

        fun getInstance(context: Context): OneViewDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    OneViewDatabase::class.java,
                    "oneview_local.db"
                ).build().also { instance = it }
            }
        }
    }
}
