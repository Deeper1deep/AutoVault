package com.deeper.autovault.transfer

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.room.withTransaction
import com.deeper.autovault.capture.CaptureEngine
import com.deeper.autovault.capture.CopyVerifier
import com.deeper.autovault.crypto.KeyState
import com.deeper.autovault.crypto.VaultKeyMissingException
import com.deeper.autovault.data.HandledEntry
import com.deeper.autovault.data.VaultDatabase
import com.deeper.autovault.data.VaultItem
import com.deeper.autovault.data.VaultKeyGuard
import com.deeper.autovault.data.VaultRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.coroutines.coroutineContext

enum class TransferKind { EXPORT, IMPORT }

enum class TransferFailure { WRONG_PASSWORD, NOT_A_BACKUP, SPACE, KEY_MISSING, OTHER }

sealed interface TransferState {
    data object Idle : TransferState
    data class Running(val kind: TransferKind, val fraction: Float, val items: Int) : TransferState
    data class Done(
        val kind: TransferKind,
        val items: Int,
        val skipped: Int,
        val galleryFailures: Int,
    ) : TransferState
    data class Failed(val kind: TransferKind, val reason: TransferFailure, val items: Int) : TransferState
}

/**
 * Export and import run in the app process, outside the activity, so they continue while
 * the lock screen is showing. There is deliberately no foreground service.
 */
object TransferManager {
    private const val SPACE_MARGIN_BYTES = 100L * 1024 * 1024

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutable = MutableStateFlow<TransferState>(TransferState.Idle)
    val state = mutable.asStateFlow()
    private var job: Job? = null

    private val busy get() = job?.isActive == true

    fun cancel() {
        job?.cancel()
    }

    fun dismiss() {
        if (!busy) mutable.value = TransferState.Idle
    }

    @Synchronized
    fun export(context: Context, target: Uri, password: CharArray) {
        if (busy) return
        val app = context.applicationContext
        mutable.value = TransferState.Running(TransferKind.EXPORT, 0f, 0)
        job = scope.launch {
            var written = 0
            var complete = false
            try {
                written = write(app, target, password)
                complete = true
                mutable.value = TransferState.Done(TransferKind.EXPORT, written, 0, 0)
            } catch (e: CancellationException) {
                mutable.value = TransferState.Idle
                throw e
            } catch (e: Exception) {
                Log.w("AutoVault", "Export failed", e)
                val reason = if (e is VaultKeyMissingException) TransferFailure.KEY_MISSING else TransferFailure.OTHER
                mutable.value = TransferState.Failed(TransferKind.EXPORT, reason, written)
            } finally {
                password.fill('\u0000')
                if (!complete) delete(app, target)
            }
        }
    }

    /** Removes a half-written or unused document. */
    fun delete(context: Context, document: Uri) {
        runCatching { DocumentsContract.deleteDocument(context.contentResolver, document) }
    }

    private suspend fun write(context: Context, target: Uri, password: CharArray): Int {
        val repository = VaultRepository(context)
        val items = VaultDatabase.get(context).dao().all().filter { repository.file(it).exists() }
        val total = items.sumOf { it.sizeBytes }
        val output = context.contentResolver.openOutputStream(target, "wt")
            ?: throw IOException("Cannot write the chosen file")
        var count = 0
        BufferedOutputStream(output).use { raw ->
            val sealed = ArchiveOutputStream(raw, password)
            val data = DataOutputStream(sealed)
            ArchiveFormat.writeSummary(data, ArchiveFormat.Summary(items.size, total))
            var done = 0L
            for (item in items) {
                coroutineContext.ensureActive()
                // Opened before the entry is announced; a copy deleted meanwhile is skipped.
                if (!repository.file(item).exists()) continue
                repository.open(item).use { reader ->
                    ArchiveFormat.writeEntry(data, entryOf(item, reader.size))
                    for (index in 0 until reader.chunkCount) {
                        coroutineContext.ensureActive()
                        val chunk = reader.chunk(index)
                        data.write(chunk)
                        done += chunk.size
                        progress(TransferKind.EXPORT, done, total, count)
                    }
                }
                count++
            }
            ArchiveFormat.writeEnd(data)
            sealed.finish()
        }
        return count
    }

    private fun entryOf(item: VaultItem, size: Long) = ArchiveEntry(
        kind = item.kind,
        displayName = item.displayName,
        mimeType = item.mimeType,
        relativePath = item.relativePath,
        mediaStoreSize = item.mediaStoreSize,
        dateModified = item.dateModified,
        dateTaken = item.dateTaken,
        mediaStoreId = item.mediaStoreId,
        createdAt = item.createdAt,
        size = size,
    )

    @Synchronized
    fun import(context: Context, source: Uri, password: CharArray, toGallery: Boolean) {
        if (busy) return
        val app = context.applicationContext
        mutable.value = TransferState.Running(TransferKind.IMPORT, 0f, 0)
        job = scope.launch {
            val counts = ImportCounts()
            try {
                read(app, source, password, toGallery, counts)
                mutable.value = TransferState.Done(
                    TransferKind.IMPORT, counts.added, counts.skipped, counts.galleryFailures,
                )
            } catch (e: CancellationException) {
                mutable.value = TransferState.Idle
                throw e
            } catch (e: Exception) {
                Log.w("AutoVault", "Import failed", e)
                val reason = when (e) {
                    is WrongPasswordException -> TransferFailure.WRONG_PASSWORD
                    is NotABackupException -> TransferFailure.NOT_A_BACKUP
                    is NoSpaceException -> TransferFailure.SPACE
                    is VaultKeyMissingException -> TransferFailure.KEY_MISSING
                    else -> TransferFailure.OTHER
                }
                mutable.value = TransferState.Failed(TransferKind.IMPORT, reason, counts.added)
            } finally {
                password.fill('\u0000')
            }
        }
    }

    private class ImportCounts(var added: Int = 0, var skipped: Int = 0, var galleryFailures: Int = 0)

    private class NoSpaceException : IOException("Not enough free space")

    private suspend fun read(
        context: Context,
        source: Uri,
        password: CharArray,
        toGallery: Boolean,
        counts: ImportCounts,
    ) {
        if (VaultKeyGuard.check(context) == KeyState.LOST) throw VaultKeyMissingException()
        val repository = VaultRepository(context)
        val database = VaultDatabase.get(context)
        val input = context.contentResolver.openInputStream(source) ?: throw IOException("Cannot read the file")
        BufferedInputStream(input).use { raw ->
            val data = DataInputStream(ArchiveInputStream(raw, password))
            val total = ArchiveFormat.readSummary(data).totalBytes
            var done = 0L
            val job = coroutineContext
            val buffer = ByteArray(1 shl 20)
            while (true) {
                job.ensureActive()
                val entry = ArchiveFormat.readEntry(data) ?: break
                val bytes = BoundedInputStream(data, entry.size)
                val present = database.dao()
                    .presentCount(entry.kind, entry.mediaStoreId, entry.mediaStoreSize) > 0
                if (present) {
                    while (true) {
                        job.ensureActive()
                        val count = bytes.read(buffer)
                        if (count < 0) break
                        done += count
                        progress(TransferKind.IMPORT, done, total, counts.added)
                    }
                    counts.skipped++
                    continue
                }
                if (repository.directory.usableSpace < entry.size + SPACE_MARGIN_BYTES) throw NoSpaceException()

                // The capture engine must not run here: it removes temporary files.
                val item = CaptureEngine.exclusive {
                    // Called for each chunk written and again for each chunk verified.
                    store(database, repository, entry, bytes) {
                        job.ensureActive()
                        progress(TransferKind.IMPORT, done, total, counts.added)
                        done = minOf(total, done + (1 shl 19))
                    }
                }
                counts.added++
                if (toGallery) {
                    try {
                        repository.restore(item)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        counts.galleryFailures++
                    }
                }
            }
        }
    }

    /** Re-encrypts one entry with this phone's Keystore key. */
    private suspend fun store(
        database: VaultDatabase,
        repository: VaultRepository,
        entry: ArchiveEntry,
        bytes: BoundedInputStream,
        onChunk: () -> Unit,
    ): VaultItem {
        val name = UUID.randomUUID().toString()
        val temporary = File(repository.directory, "$name.tmp")
        val target = File(repository.directory, name)
        var saved = false
        try {
            val result = CopyVerifier.encryptAndVerify(repository.cipher, bytes, temporary, name, onChunk)
            if (result.plainBytes != entry.size) throw IOException("Backup is incomplete")
            if (!temporary.renameTo(target)) throw IOException("Could not finish the encrypted file")
            val item = VaultItem(
                kind = entry.kind,
                displayName = entry.displayName,
                mimeType = entry.mimeType,
                sizeBytes = entry.size,
                mediaStoreSize = entry.mediaStoreSize,
                dateModified = entry.dateModified,
                dateTaken = entry.dateTaken,
                relativePath = entry.relativePath,
                mediaStoreId = entry.mediaStoreId,
                fileName = name,
                iv = result.iv,
                createdAt = entry.createdAt,
            )
            return withContext(NonCancellable) {
                val id = database.withTransaction {
                    database.dao().markHandled(
                        HandledEntry(entry.kind, entry.mediaStoreId, entry.mediaStoreSize, entry.dateModified),
                    )
                    database.dao().insert(item)
                }
                saved = true
                item.copy(id = id)
            }
        } finally {
            if (!saved) {
                temporary.delete()
                target.delete()
            }
        }
    }

    private fun progress(kind: TransferKind, done: Long, total: Long, items: Int) {
        val fraction = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
        mutable.value = TransferState.Running(kind, fraction, items)
    }
}
