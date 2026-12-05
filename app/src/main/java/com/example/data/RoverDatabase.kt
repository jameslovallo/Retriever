package com.example.data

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

@Entity(tableName = "mounted_remotes")
data class MountedRemoteEntity(
    @PrimaryKey val id: String,
    val volumeName: String,
    val rcloneSectionName: String,
    val providerId: String,
    val providerDisplayName: String,
    val accountLabel: String,
    val encryptedConfigJson: String,
    val isMounted: Boolean,
    val syncStatus: String,
    val lastSyncedAt: Long,
    val createdAt: Long,
    val usedBytes: Long? = null,
    val totalBytes: Long? = null
)

@Entity(tableName = "cached_documents")
data class CachedDocumentEntity(
    @PrimaryKey val documentId: String,
    val remoteId: String,
    val parentDocumentId: String,
    val relativePath: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val isDirectory: Boolean
)

@Dao
interface MountedRemoteDao {
    @Query("SELECT * FROM mounted_remotes ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<MountedRemoteEntity>>

    @Query("SELECT * FROM mounted_remotes ORDER BY createdAt DESC")
    suspend fun getAll(): List<MountedRemoteEntity>

    @Query("SELECT * FROM mounted_remotes WHERE isMounted = 1 ORDER BY volumeName ASC")
    fun getMountedSync(): List<MountedRemoteEntity>

    @Query("SELECT * FROM mounted_remotes WHERE id = :id LIMIT 1")
    fun getByIdSync(id: String): MountedRemoteEntity?

    @Query("SELECT * FROM mounted_remotes WHERE rcloneSectionName = :sectionName LIMIT 1")
    fun getBySectionNameSync(sectionName: String): MountedRemoteEntity?

    @Query("SELECT COUNT(*) FROM mounted_remotes WHERE LOWER(TRIM(volumeName)) = LOWER(TRIM(:name)) AND id != :excludeId")
    suspend fun countByNameIgnoreCase(name: String, excludeId: String = ""): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: MountedRemoteEntity)

    @Query("DELETE FROM mounted_remotes WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("UPDATE mounted_remotes SET isMounted = :isMounted, syncStatus = :status WHERE id = :id")
    suspend fun updateMountState(id: String, isMounted: Boolean, status: String)

    @Query("UPDATE mounted_remotes SET volumeName = :newName, rcloneSectionName = :newSection WHERE id = :id")
    suspend fun renameVolume(id: String, newName: String, newSection: String)

    @Query("UPDATE mounted_remotes SET lastSyncedAt = :timestamp, syncStatus = :status, usedBytes = :usedBytes, totalBytes = :totalBytes WHERE id = :id")
    suspend fun updateSyncStats(
        id: String,
        timestamp: Long,
        status: String,
        usedBytes: Long?,
        totalBytes: Long?
    )

    @Query("UPDATE mounted_remotes SET encryptedConfigJson = :encryptedConfigJson WHERE id = :id")
    fun updateEncryptedConfigSync(id: String, encryptedConfigJson: String)
}

@Dao
interface CachedDocumentDao {
    @Query("SELECT * FROM cached_documents WHERE parentDocumentId = :parentDocumentId ORDER BY isDirectory DESC, displayName ASC")
    fun getChildrenSync(parentDocumentId: String): List<CachedDocumentEntity>

    @Query("SELECT * FROM cached_documents WHERE documentId = :documentId LIMIT 1")
    fun getByIdSync(documentId: String): CachedDocumentEntity?

    @Query("SELECT * FROM cached_documents WHERE remoteId = :remoteId AND LOWER(displayName) LIKE '%' || LOWER(:query) || '%' ORDER BY isDirectory DESC, displayName ASC LIMIT 100")
    fun searchSync(remoteId: String, query: String): List<CachedDocumentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertAllSync(items: List<CachedDocumentEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertSync(item: CachedDocumentEntity)

    @Query("DELETE FROM cached_documents WHERE parentDocumentId = :parentDocumentId")
    fun deleteByParentSync(parentDocumentId: String)

    @Query("DELETE FROM cached_documents WHERE documentId = :documentId OR documentId LIKE :documentId || '/%'")
    fun deleteSubtreeSync(documentId: String)

    @Query("DELETE FROM cached_documents WHERE remoteId = :remoteId")
    fun deleteAllForRemoteSync(remoteId: String)
}

@Database(
    entities = [MountedRemoteEntity::class, CachedDocumentEntity::class],
    version = 1,
    exportSchema = false
)
abstract class RoverDatabase : RoomDatabase() {
    abstract fun mountedRemoteDao(): MountedRemoteDao
    abstract fun cachedDocumentDao(): CachedDocumentDao

    companion object {
        @Volatile
        private var instance: RoverDatabase? = null

        fun getInstance(context: Context): RoverDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    RoverDatabase::class.java,
                    "rover_storage.db"
                )
                    .allowMainThreadQueries() // Needed only for synchronous ContentProvider queries on binder threads when offloaded
                    .build()
                    .also { instance = it }
            }
        }

        internal fun resetForTest() {
            synchronized(this) {
                instance?.close()
                instance = null
            }
        }
    }
}
