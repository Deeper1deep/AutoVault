package com.deeper.autovault

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.deeper.autovault.crypto.ChunkedCipher
import com.deeper.autovault.data.DuplicateFinder
import com.deeper.autovault.data.toHex
import com.deeper.autovault.data.ItemState
import com.deeper.autovault.data.MediaKind
import com.deeper.autovault.data.Reconciler
import com.deeper.autovault.data.VaultDatabase
import com.deeper.autovault.data.VaultItem
import com.deeper.autovault.data.VaultWriter
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import javax.crypto.KeyGenerator

/** Each case sets up what a process killed at one point would leave, then reconciles. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CrashRecoveryTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val database = Room.inMemoryDatabaseBuilder(context, VaultDatabase::class.java)
        .allowMainThreadQueries().build()
    private val directory = File(context.filesDir, "recovery").apply { mkdirs() }
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val cipher = ChunkedCipher(chunkSize = 64) { key }
    private val jpeg = byteArrayOf(-1, -40, -1) + ByteArray(200) { it.toByte() }

    @After
    fun close() = database.close()

    private fun record(name: String, state: ItemState = ItemState.COMPLETE) = VaultItem(
        kind = MediaKind.IMAGE, displayName = "$name.jpg", mimeType = "image/jpeg",
        sizeBytes = jpeg.size.toLong(), mediaStoreSize = jpeg.size.toLong(), dateModified = 5, dateTaken = 6,
        relativePath = "DCIM/", mediaStoreId = 7, fileName = name, iv = ByteArray(0), createdAt = 8, state = state,
        formatVersion = ChunkedCipher.FORMAT_CURRENT,
    )

    private fun seal(name: String) = File(directory, name).also { file ->
        file.outputStream().use { cipher.encrypt(jpeg.inputStream(), it, name) }
    }

    private fun reconcile() = runBlocking { Reconciler(database, cipher, directory).run() }

    private fun names() = runBlocking { database.dao().all().map { it.displayName } }

    private fun rows() = runBlocking { database.dao().fileNames() }

    @Test
    fun aFinishedFileWithAPendingRowIsCompleted() = runBlocking {
        database.dao().insert(record("a", ItemState.PENDING))
        seal("a")
        assertTrue(names().isEmpty())
        reconcile()
        val item = database.dao().all().single()
        assertEquals("a.jpg", item.displayName)
        assertEquals(jpeg.size.toLong(), item.sizeBytes)
        cipher.open(File(directory, "a"), "a", item.iv, item.formatVersion).use { assertEquals(jpeg.size.toLong(), it.size) }
    }

    @Test
    fun aPendingRowWithoutAValidFileIsDiscarded() = runBlocking {
        database.dao().insert(record("missing", ItemState.PENDING))
        database.dao().insert(record("half", ItemState.PENDING))
        File(directory, "half.tmp").writeBytes(ByteArray(10))
        database.dao().insert(record("broken", ItemState.PENDING))
        File(directory, "broken").writeBytes(ByteArray(10))
        reconcile()
        assertTrue(rows().isEmpty())
        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun aReadableFileWithoutARowIsRecoveredAndAnUnreadableOneRemoved() {
        seal("orphan")
        File(directory, "junk").writeBytes(ByteArray(100) { 1 })
        reconcile()
        assertEquals(listOf("recovered_orphan.jpg"), names())
        assertFalse(File(directory, "junk").exists())
    }

    @Test
    fun anOldFormatFileWithoutARowIsRecoveredToo() = runBlocking {
        LegacyFile.write(File(directory, "older"), key, "older", jpeg, chunkSize = 64)
        reconcile()
        assertEquals(ChunkedCipher.FORMAT_LEGACY, database.dao().all().single().formatVersion)
    }

    @Test
    fun anInterruptedDeleteIsFinished() = runBlocking {
        database.dao().insert(record("gone", ItemState.DELETING))
        seal("gone")
        reconcile()
        assertTrue(rows().isEmpty())
        assertFalse(File(directory, "gone").exists())
    }

    @Test
    fun aFailedWriteLeavesNothing() = runBlocking {
        val failing = object : InputStream() {
            override fun read(): Int = throw IOException("source vanished")
        }
        val outcome = runCatching { VaultWriter(database, cipher, directory).write(record("x"), failing, null) }
        assertTrue(outcome.isFailure)
        assertTrue(rows().isEmpty())
        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun importMatchesContentNotMediaStoreIds() = runBlocking {
        val writer = VaultWriter(database, cipher, directory)
        writer.write(record("here"), jpeg.inputStream(), null)
        val finder = DuplicateFinder(database.dao(), cipher, directory)
        val size = jpeg.size.toLong()
        val hash = writer.write(record("probe"), jpeg.inputStream(), null)!!.contentHash!!

        // Same name, size, date and bytes: already held, whatever id the other phone gave it.
        val candidates = finder.candidates("here.jpg", size, 6)
        assertTrue(finder.isAmong(candidates, hash))
        // Same id and size but another name, date or content: a different file.
        assertTrue(finder.candidates("other.jpg", size, 6).isEmpty())
        assertTrue(finder.candidates("here.jpg", size, 7).isEmpty())
        assertFalse(finder.isAmong(candidates, "0".repeat(64)))
    }

    @Test
    fun aCopyWithoutAStoredHashIsStillMatched() = runBlocking {
        LegacyFile.write(File(directory, "old"), key, "old", jpeg, chunkSize = 64)
        database.dao().insert(record("old").copy(formatVersion = ChunkedCipher.FORMAT_LEGACY))
        val finder = DuplicateFinder(database.dao(), cipher, directory)
        val expected = MessageDigest.getInstance("SHA-256").digest(jpeg).toHex()
        assertTrue(finder.isAmong(finder.candidates("old.jpg", jpeg.size.toLong(), 6), expected))
    }

    @Test
    fun aTurnedDownWriteLeavesNothing() = runBlocking {
        val stored = VaultWriter(database, cipher, directory).write(record("dup"), jpeg.inputStream(), null) { false }
        assertNull(stored)
        assertTrue(rows().isEmpty())
        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun aSuccessfulWriteIsCompleteAndSurvivesReconcile() = runBlocking {
        VaultWriter(database, cipher, directory).write(record("ok"), jpeg.inputStream(), null)
        reconcile()
        assertEquals(listOf("ok.jpg"), names())
        assertTrue(File(directory, "ok").exists())
    }
}
