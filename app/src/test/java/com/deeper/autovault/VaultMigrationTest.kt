package com.deeper.autovault

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.deeper.autovault.crypto.ChunkedCipher
import com.deeper.autovault.data.HandledEntry
import com.deeper.autovault.data.MediaKind
import com.deeper.autovault.data.VaultDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import javax.crypto.KeyGenerator

/** Upgrades real version-1 database files, the layout of the build already installed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class VaultMigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val cipher = ChunkedCipher { key }
    private val directory = File(context.filesDir, "vault").apply { mkdirs() }

    private fun plain(i: Int) = ByteArray(100) { (it * i).toByte() }

    private fun createVersion1(name: String, withHandled: Boolean) {
        val file = context.getDatabasePath(name)
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL(
                "CREATE TABLE `items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `kind` TEXT NOT NULL, " +
                    "`displayName` TEXT NOT NULL, `mimeType` TEXT NOT NULL, `sizeBytes` INTEGER NOT NULL, " +
                    "`size` INTEGER NOT NULL, `dateModified` INTEGER NOT NULL, `dateTaken` INTEGER NOT NULL, " +
                    "`relativePath` TEXT NOT NULL, `mediaStoreId` INTEGER NOT NULL, `fileName` TEXT NOT NULL, " +
                    "`iv` BLOB NOT NULL, `createdAt` INTEGER NOT NULL)",
            )
            db.execSQL("CREATE INDEX `index_items_dateTaken` ON `items` (`dateTaken`)")
            db.execSQL("CREATE INDEX `index_items_kind_size_dateModified` ON `items` (`kind`, `size`, `dateModified`)")
            if (withHandled) {
                db.execSQL(
                    "CREATE TABLE `handled` (`kind` TEXT NOT NULL, `mediaStoreId` INTEGER NOT NULL, " +
                        "`size` INTEGER NOT NULL, `dateModified` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`kind`, `mediaStoreId`, `size`, `dateModified`))",
                )
                db.execSQL("INSERT INTO handled VALUES ('IMAGE', 7, 100, 5)")
            }
            for (i in 1..3) {
                // A real encrypted file in the old format, as the installed build left it.
                val iv = LegacyFile.write(File(directory, "file-$i"), key, "file-$i", plain(i))
                db.execSQL(
                    "INSERT INTO items VALUES (?, 'IMAGE', ?, 'image/jpeg', 100, 100, 5, ?, 'DCIM/Camera/', ?, ?, ?, 9)",
                    arrayOf<Any>(i, "IMG_$i.jpg", i * 1000L, 6L + i, "file-$i", iv),
                )
            }
            db.version = 1
        }
    }

    private fun upgradeAndCheck(name: String, withHandled: Boolean) = runBlocking {
        createVersion1(name, withHandled)
        val database = VaultDatabase.builder(context, name).allowMainThreadQueries().build()
        try {
            val dao = database.dao()
            // Opening runs the migrations and Room then validates every table.
            val items = dao.all()
            assertEquals(VaultDatabase.VERSION, database.openHelper.readableDatabase.version)
            assertEquals(listOf("IMG_1.jpg", "IMG_2.jpg", "IMG_3.jpg"), items.map { it.displayName })
            assertEquals(listOf("file-1", "file-2", "file-3"), items.map { it.fileName })
            // The gate: every existing copy still opens with what the migrated row says.
            items.forEachIndexed { index, item ->
                assertEquals(ChunkedCipher.FORMAT_LEGACY, item.formatVersion)
                val out = ByteArrayOutputStream()
                cipher.decrypt(File(directory, item.fileName), item.fileName, item.iv, item.formatVersion, out)
                assertArrayEquals(plain(index + 1), out.toByteArray())
            }
            assertEquals(if (withHandled) 1 else 0, dao.handledCount(MediaKind.IMAGE, 7, 100, 5))
            dao.markHandled(HandledEntry(MediaKind.VIDEO, 1, 2, 3))
            assertEquals(1, dao.handledCount(MediaKind.VIDEO, 1, 2, 3))
        } finally {
            database.close()
        }
    }

    @Test
    fun theInstalledSchemaKeepsEveryRow() = upgradeAndCheck("installed.db", withHandled = true)

    @Test
    fun aFileWithOnlyItemsGainsTheHandledTable() = upgradeAndCheck("items-only.db", withHandled = false)
}
