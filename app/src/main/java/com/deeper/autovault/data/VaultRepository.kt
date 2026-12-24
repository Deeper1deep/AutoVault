package com.deeper.autovault.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.deeper.autovault.crypto.ChunkedCipher
import com.deeper.autovault.crypto.VaultKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.coroutines.coroutineContext

class VaultRepository(context: Context) {
    private val app = context.applicationContext
    private val dao = VaultDatabase.get(app).dao()

    val cipher = ChunkedCipher { VaultKey.get() }
    val directory: File get() = File(app.filesDir, "vault").apply { mkdirs() }

    fun observeItems() = dao.observeAll()

    suspend fun item(id: Long) = dao.byId(id)

    fun file(item: VaultItem) = File(directory, item.fileName)

    fun open(item: VaultItem) = cipher.open(file(item), item.fileName, item.iv, item.formatVersion)

    suspend fun delete(item: VaultItem) = withContext(Dispatchers.IO) {
        // Marked first, so an interrupted delete is finished later instead of "recovered".
        dao.markDeleting(item.id)
        file(item).delete()
        dao.delete(item.id)
    }

    /** Writes the decrypted copy back into the gallery and returns the folder it went to. */
    suspend fun restore(item: VaultItem): String = withContext(Dispatchers.IO) {
        val folder = CopyRules.restoreDirectory(item.kind)
        val collection = if (item.kind == MediaKind.IMAGE) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, item.displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, item.mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
            put(MediaStore.MediaColumns.DATE_TAKEN, item.dateTaken)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val resolver = app.contentResolver
        val target: Uri = resolver.insert(collection, values) ?: throw IOException("Gallery refused the file")
        try {
            val job = coroutineContext
            val output = resolver.openOutputStream(target) ?: throw IOException("Cannot write to the gallery")
            output.use {
                cipher.decrypt(file(item), item.fileName, item.iv, item.formatVersion, it) { job.ensureActive() }
            }
            val published = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(target, published, null, null)
        } catch (error: Throwable) {
            resolver.delete(target, null, null)
            throw error
        }
        folder
    }
}
