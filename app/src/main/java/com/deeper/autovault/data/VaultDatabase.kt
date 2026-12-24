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
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.deeper.autovault.crypto.ChunkedCipher
import kotlinx.coroutines.flow.Flow

enum class ItemState {
    /** Being written; not shown until complete. */
    PENDING,
    COMPLETE,

    /** The user deleted it; the file and row are on their way out. */
    DELETING,
}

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
    @ColumnInfo(defaultValue = "'COMPLETE'") val state: ItemState = ItemState.COMPLETE,
    /** SHA-256 of the plaintext, or null for copies made before it was recorded. */
    val contentHash: String? = null,
    /** See [ChunkedCipher]. Rows from before this column are version 1. */
    @ColumnInfo(defaultValue = "1") val formatVersion: Int = ChunkedCipher.FORMAT_LEGACY,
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
    @Query("SELECT * FROM items WHERE state = 'COMPLETE' ORDER BY dateTaken DESC, id DESC")
    fun observeAll(): Flow<List<VaultItem>>

    @Query("SELECT * FROM items WHERE id = :id")
    suspend fun byId(id: Long): VaultItem?

    @Query("SELECT * FROM items WHERE state = 'COMPLETE' ORDER BY id")
    suspend fun all(): List<VaultItem>

    @Query(
        "SELECT * FROM items WHERE displayName = :name AND sizeBytes = :size AND dateTaken = :dateTaken " +
            "AND state = 'COMPLETE'",
    )
    suspend fun lookalikes(name: String, size: Long, dateTaken: Long): List<VaultItem>

    @Query("UPDATE items SET contentHash = :hash WHERE id = :id")
    suspend fun setContentHash(id: Long, hash: String)

    @Query("SELECT COUNT(*) FROM items")
    suspend fun count(): Int

    @Query("SELECT * FROM items WHERE state != 'COMPLETE'")
    suspend fun unfinished(): List<VaultItem>

    @Query("SELECT fileName FROM items")
    suspend fun fileNames(): List<String>

    @Query(
        "UPDATE items SET state = 'COMPLETE', iv = :iv, sizeBytes = :sizeBytes, contentHash = :hash " +
            "WHERE id = :id",
    )
    suspend fun complete(id: Long, iv: ByteArray, sizeBytes: Long, hash: String?)

    @Query("UPDATE items SET state = 'DELETING' WHERE id = :id")
    suspend fun markDeleting(id: Long)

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
            "AND (mediaStoreId = :mediaStoreId OR displayName = :name) AND state = 'COMPLETE'",
    )
    suspend fun inVaultCount(kind: MediaKind, mediaStoreId: Long, size: Long, dateModified: Long, name: String): Int
}

object VaultMigrations {
    /**
     * Every build so far already created `handled` at version 1, so the table is normally
     * there; IF NOT EXISTS also covers a version-1 file that only has `items`.
     */
    private val FROM_1_TO_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `handled` (`kind` TEXT NOT NULL, `mediaStoreId` INTEGER NOT NULL, " +
                    "`size` INTEGER NOT NULL, `dateModified` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`kind`, `mediaStoreId`, `size`, `dateModified`))",
            )
        }
    }

    private val FROM_2_TO_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `items` ADD COLUMN `state` TEXT NOT NULL DEFAULT 'COMPLETE'")
        }
    }

    private val FROM_3_TO_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `items` ADD COLUMN `contentHash` TEXT")
        }
    }

    private val FROM_4_TO_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `items` ADD COLUMN `formatVersion` INTEGER NOT NULL DEFAULT 1")
        }
    }

    val ALL: Array<Migration> = arrayOf(FROM_1_TO_2, FROM_2_TO_3, FROM_3_TO_4, FROM_4_TO_5)
}

@Database(entities = [VaultItem::class, HandledEntry::class], version = VaultDatabase.VERSION, exportSchema = true)
abstract class VaultDatabase : RoomDatabase() {
    abstract fun dao(): VaultDao

    companion object {
        const val VERSION = 5
        private const val NAME = "vault.db"

        /** The only way the database is opened, so tests run the same migrations. */
        fun builder(context: Context, name: String = NAME) =
            Room.databaseBuilder(context.applicationContext, VaultDatabase::class.java, name)
                .addMigrations(*VaultMigrations.ALL)

        @Volatile
        private var instance: VaultDatabase? = null

        fun get(context: Context): VaultDatabase = instance ?: synchronized(this) {
            instance ?: builder(context).build()
                .also { instance = it }
        }
    }
}
