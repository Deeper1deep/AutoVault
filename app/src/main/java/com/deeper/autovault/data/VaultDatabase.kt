package com.deeper.autovault.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "items", indices = [Index("dateTaken"), Index("kind", "size", "dateModified")])
data class VaultItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: MediaKind,
    val displayName: String,
    val mimeType: String,
    /** Size of the media in bytes (the plaintext). */
    val sizeBytes: Long,
    /** Size MediaStore reported; used with [dateModified] for dedupe. */
    @ColumnInfo(name = "size") val mediaStoreSize: Long,
    val dateModified: Long,
    val dateTaken: Long,
    val relativePath: String,
    val mediaStoreId: Long,
    val fileName: String,
    val iv: ByteArray,
    val createdAt: Long,
)

/** Ledger of everything ever copied. It outlives deleted copies so they are not copied again. */
@Entity(tableName = "handled", primaryKeys = ["kind", "mediaStoreId", "size", "dateModified"])
data class HandledEntry(
    val kind: MediaKind,
    val mediaStoreId: Long,
    val size: Long,
    val dateModified: Long,
)

@Dao
interface VaultDao {
    @Query("SELECT * FROM items ORDER BY dateTaken DESC, id DESC")
    fun observeAll(): Flow<List<VaultItem>>

    @Query("SELECT * FROM items WHERE id = :id")
    suspend fun byId(id: Long): VaultItem?

    @Query("SELECT * FROM items ORDER BY id")
    suspend fun all(): List<VaultItem>

    @Query("SELECT COUNT(*) FROM items WHERE kind = :kind AND mediaStoreId = :mediaStoreId AND size = :size")
    suspend fun presentCount(kind: MediaKind, mediaStoreId: Long, size: Long): Int

    @Insert
    suspend fun insert(item: VaultItem): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun markHandled(entry: HandledEntry)

    @Query("DELETE FROM items WHERE id = :id")
    suspend fun delete(id: Long)

    @Query(
        "SELECT COUNT(*) FROM handled WHERE kind = :kind AND mediaStoreId = :mediaStoreId " +
            "AND size = :size AND dateModified = :dateModified",
    )
    suspend fun handledCount(kind: MediaKind, mediaStoreId: Long, size: Long, dateModified: Long): Int

    /** Also matches by name, in case the media database was rebuilt and ids changed. */
    @Query(
        "SELECT COUNT(*) FROM items WHERE kind = :kind AND size = :size AND dateModified = :dateModified " +
            "AND (mediaStoreId = :mediaStoreId OR displayName = :name)",
    )
    suspend fun inVaultCount(kind: MediaKind, mediaStoreId: Long, size: Long, dateModified: Long, name: String): Int
}

@Database(entities = [VaultItem::class, HandledEntry::class], version = 1, exportSchema = false)
abstract class VaultDatabase : RoomDatabase() {
    abstract fun dao(): VaultDao

    companion object {
        @Volatile
        private var instance: VaultDatabase? = null

        fun get(context: Context): VaultDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, VaultDatabase::class.java, "vault.db")
                .build()
                .also { instance = it }
        }
    }
}
