package com.deeper.autovault.capture

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import com.deeper.autovault.data.CopyRules
import com.deeper.autovault.data.HandledEntry
import com.deeper.autovault.data.MediaCandidate
import com.deeper.autovault.data.MediaKind
import com.deeper.autovault.data.PassError
import com.deeper.autovault.data.Settings
import com.deeper.autovault.data.VaultDatabase
import com.deeper.autovault.data.VaultItem
import com.deeper.autovault.data.VaultRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.UUID

/** The single copy routine shared by every trigger; the mutex keeps passes from overlapping. */
object CaptureEngine {
    private const val TAG = "AutoVault"
    private const val SPACE_MARGIN_BYTES = 100L * 1024 * 1024

    private val mutex = Mutex()
    private val running = MutableStateFlow(false)
    val isRunning = running.asStateFlow()

    /** [manual] copies even while automatic copying is paused. */
    suspend fun runPass(context: Context, manual: Boolean = false) = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val settings = Settings(app)
        mutex.withLock {
            if (!manual && !settings.isEnabled()) return@withLock
            val kinds = MediaKind.entries.filter { MediaAccess.canRead(app, it) }
            if (kinds.isEmpty()) return@withLock
            running.value = true
            try {
                val repository = VaultRepository(app)
                removeLeftovers(repository)
                var error = PassError.NONE
                for (kind in kinds) {
                    val result = copyNew(app, settings, repository, kind)
                    if (result != PassError.NONE) error = result
                }
                settings.recordPass(System.currentTimeMillis(), error)
            } finally {
                running.value = false
            }
        }
    }

    private suspend fun copyNew(
        context: Context,
        settings: Settings,
        repository: VaultRepository,
        kind: MediaKind,
    ): PassError {
        val state = settings.collectionState(kind, System.currentTimeMillis() / 1000)
        val floor = CopyRules.queryFloor(state.baselineSeconds, state.cursor)
        val dao = VaultDatabase.get(context).dao()
        val done = mutableListOf<MediaCandidate>()
        val failed = mutableListOf<MediaCandidate>()
        var error = PassError.NONE

        for (item in MediaStoreSource.query(context, kind, floor)) {
            kotlin.coroutines.coroutineContext.ensureActive()
            val known = dao.handledCount(kind, item.id, item.size, item.dateModified) > 0 ||
                dao.inVaultCount(kind, item.id, item.size, item.dateModified, item.displayName) > 0
            val handled = if (known) setOf(item.dedupeKey) else emptySet()
            if (!CopyRules.shouldCopy(item, state.baselineSeconds, handled)) {
                if (known) done += item
                continue
            }
            if (repository.directory.usableSpace < item.size + SPACE_MARGIN_BYTES) {
                failed += item
                error = PassError.SPACE
                continue
            }
            try {
                if (copy(context, repository, item)) {
                    done += item
                    // Saved per item, so a long pass that gets stopped does not lose its place.
                    settings.saveCursor(kind, CopyRules.advance(state.cursor, done, failed))
                } else {
                    failed += item
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: FileNotFoundException) {
                // Deleted between the query and the read: nothing left to copy.
                Log.i(TAG, "Item ${item.id} disappeared before it could be copied")
            } catch (e: Exception) {
                Log.w(TAG, "Could not copy item ${item.id}", e)
                failed += item
                if (error == PassError.NONE) error = PassError.COPY
            }
        }
        settings.saveCursor(kind, CopyRules.advance(state.cursor, done, failed))
        return error
    }

    /** Returns false when the file changed while it was read (still being written). */
    private suspend fun copy(context: Context, repository: VaultRepository, item: MediaCandidate): Boolean {
        val name = UUID.randomUUID().toString()
        val temporary = File(repository.directory, "$name.tmp")
        val target = File(repository.directory, name)
        var saved = false
        try {
            val input = context.contentResolver.openInputStream(MediaStoreSource.uri(item.kind, item.id))
                ?: throw IOException("No stream for item ${item.id}")
            val job = kotlin.coroutines.coroutineContext
            val result = input.use { source ->
                temporary.outputStream().use { sink ->
                    repository.cipher.encrypt(source, sink, name) { job.ensureActive() }
                        .also { sink.fd.sync() }
                }
            }
            val after = MediaStoreSource.reload(context, item.kind, item.id)
            if (after != null && after.dedupeKey != item.dedupeKey) return false
            if (!temporary.renameTo(target)) throw IOException("Could not finish the encrypted file")

            val database = VaultDatabase.get(context)
            // Not cancellable: once the record is committed the file must not be cleaned up.
            val id = withContext(NonCancellable) {
                val id = database.withTransaction {
                    database.dao().markHandled(
                        HandledEntry(item.kind, item.id, item.size, item.dateModified),
                    )
                    database.dao().insert(
                        VaultItem(
                            kind = item.kind,
                            displayName = item.displayName,
                            mimeType = item.mimeType,
                            sizeBytes = result.plainBytes,
                            mediaStoreSize = item.size,
                            dateModified = item.dateModified,
                            dateTaken = item.effectiveDateTaken,
                            relativePath = item.relativePath,
                            mediaStoreId = item.id,
                            fileName = name,
                            iv = result.iv,
                            createdAt = System.currentTimeMillis(),
                        ),
                    )
                }
                saved = true
                id
            }
            Notifier.notifySaved(context, id, item.kind, item.displayName)
            return true
        } finally {
            if (!saved) {
                temporary.delete()
                target.delete()
            }
        }
    }

    /**
     * Half-written files from a process killed mid-copy. Only temporary files are removed:
     * a finished encrypted file is never deleted here, even if the database lost its record.
     */
    private fun removeLeftovers(repository: VaultRepository) {
        repository.directory.listFiles { file -> file.name.endsWith(".tmp") }?.forEach { it.delete() }
    }
}
