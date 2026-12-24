package com.deeper.autovault.capture

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import com.deeper.autovault.crypto.KeyState
import com.deeper.autovault.data.CopyRules
import com.deeper.autovault.data.FailedItem
import com.deeper.autovault.data.HandledEntry
import com.deeper.autovault.data.MediaCandidate
import com.deeper.autovault.data.MediaKind
import com.deeper.autovault.data.PassError
import com.deeper.autovault.data.Probe
import com.deeper.autovault.data.Settings
import com.deeper.autovault.data.StabilityRules
import com.deeper.autovault.data.VaultDatabase
import com.deeper.autovault.data.VaultItem
import com.deeper.autovault.data.VaultKeyGuard
import com.deeper.autovault.data.VaultRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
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

    /** Runs [block] while no copy pass can touch the vault. */
    suspend fun <T> exclusive(block: suspend () -> T): T = mutex.withLock { block() }

    /**
     * [manual] copies even while automatic copying is paused. Returns true if a file was
     * still being written and another pass is worth running soon.
     */
    suspend fun runPass(context: Context, manual: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val settings = Settings(app)
        mutex.withLock {
            if (!manual && !settings.isEnabled()) return@withLock false
            val kinds = MediaKind.entries.filter { MediaAccess.canRead(app, it) }
            if (kinds.isEmpty()) return@withLock false
            // No key and copies that need it: stop, and leave everything as it is.
            if (VaultKeyGuard.check(app) == KeyState.LOST) return@withLock false
            running.value = true
            try {
                val repository = VaultRepository(app)
                removeLeftovers(repository)
                settings.applyRescanRequest()
                var error = PassError.NONE
                var waiting = false
                for (kind in kinds) {
                    val result = copyNew(app, settings, repository, kind)
                    if (result.error != PassError.NONE) error = result.error
                    waiting = waiting || result.waiting
                }
                settings.recordPass(System.currentTimeMillis(), error)
                waiting
            } finally {
                running.value = false
            }
        }
    }

    private class KindResult(val error: PassError, val waiting: Boolean)

    private enum class Outcome { COPIED, NOT_READY }

    private suspend fun copyNew(
        context: Context,
        settings: Settings,
        repository: VaultRepository,
        kind: MediaKind,
    ): KindResult {
        val state = settings.collectionState(kind, System.currentTimeMillis() / 1000)
        val floor = CopyRules.queryFloor(state.baselineSeconds, state.cursor)
        val dao = VaultDatabase.get(context).dao()
        val done = mutableListOf<MediaCandidate>()
        // Failed or not ready: the cursor must not move past these.
        val held = mutableListOf<MediaCandidate>()
        val wanted = mutableListOf<MediaCandidate>()
        var error = PassError.NONE
        var waiting = false

        val recent = MediaStoreSource.query(context, kind, floor)
        // Earlier failures are retried by id, however old they are.
        val recentIds = recent.mapTo(HashSet()) { it.id }
        val retries = settings.failedItems().filter { it.kind == kind && it.mediaStoreId !in recentIds }
            .mapNotNull { failure ->
                val item = MediaStoreSource.reload(context, kind, failure.mediaStoreId)
                if (item == null) settings.setFailed(failure, false)
                item
            }

        for (item in retries + recent) {
            kotlin.coroutines.coroutineContext.ensureActive()
            val known = dao.handledCount(kind, item.id, item.size, item.dateModified) > 0 ||
                dao.inVaultCount(kind, item.id, item.size, item.dateModified, item.displayName) > 0
            val handled = if (known) setOf(item.dedupeKey) else emptySet()
            if (item.pending) {
                held += item
                waiting = true
            } else if (CopyRules.shouldCopy(item, state.baselineSeconds, handled)) {
                wanted += item
            } else if (known) {
                done += item
                settings.setFailed(FailedItem(kind, item.id), false)
            }
        }

        // First look at every file, one shared pause, then a second look just before copying.
        // A failure here is reported by the second look, inside the per-item error handling.
        val first = wanted.associate { it.id to runCatching { probe(context, it) }.getOrNull() }
        if (wanted.isNotEmpty()) delay(StabilityRules.SETTLE_MS)

        for (item in wanted) {
            kotlin.coroutines.coroutineContext.ensureActive()
            val failure = FailedItem(kind, item.id)
            // Read per item so that switching a folder off takes effect immediately.
            if (!settings.selection().includes(item.relativePath)) {
                settings.setFailed(failure, false)
                continue
            }
            if (repository.directory.usableSpace < item.size + SPACE_MARGIN_BYTES) {
                held += item
                error = PassError.SPACE
                settings.setFailed(failure, true)
                continue
            }
            try {
                val before = first[item.id]
                val now = probe(context, item)
                if (now == null) {
                    settings.setFailed(failure, false)
                    continue
                }
                val outcome = if (before == null || !StabilityRules.isStable(before, now) ||
                    isStillRecording(context, item)
                ) {
                    Outcome.NOT_READY
                } else {
                    copy(context, repository, item, now)
                }
                if (outcome == Outcome.COPIED) {
                    done += item
                    settings.setFailed(failure, false)
                    settings.recordCopy(System.currentTimeMillis())
                    // Saved per item, so a long pass that gets stopped does not lose its place.
                    settings.saveCursor(kind, CopyRules.advance(state.cursor, done, held))
                } else {
                    held += item
                    waiting = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: FileNotFoundException) {
                // Deleted between the query and the read: nothing left to copy.
                Log.i(TAG, "Item ${item.id} disappeared before it could be copied")
                settings.setFailed(failure, false)
            } catch (e: Exception) {
                Log.w(TAG, "Could not copy item ${item.id}", e)
                held += item
                settings.setFailed(failure, true)
                if (error == PassError.NONE) error = PassError.COPY
            }
        }
        settings.saveCursor(kind, CopyRules.advance(state.cursor, done, held))
        return KindResult(error, waiting)
    }

    /** Null if MediaStore no longer lists the item. */
    private fun probe(context: Context, item: MediaCandidate): Probe? =
        MediaStoreSource.reload(context, item.kind, item.id)?.let {
            Probe(it.size, MediaStoreSource.fileLength(context, it), it.dateModified, it.pending)
        }

    private fun isStillRecording(context: Context, item: MediaCandidate): Boolean =
        item.kind == MediaKind.VIDEO && StabilityRules.mayStillBeRecording(
            MediaStoreSource.isReadableVideo(context, item.id),
            item.dateModified,
            System.currentTimeMillis() / 1000,
        )

    private suspend fun copy(
        context: Context,
        repository: VaultRepository,
        item: MediaCandidate,
        expected: Probe,
    ): Outcome {
        val name = UUID.randomUUID().toString()
        val temporary = File(repository.directory, "$name.tmp")
        val target = File(repository.directory, name)
        var saved = false
        try {
            val input = context.contentResolver.openInputStream(MediaStoreSource.uri(item.kind, item.id))
                ?: throw IOException("No stream for item ${item.id}")
            val job = kotlin.coroutines.coroutineContext
            val result = input.use { source ->
                CopyVerifier.encryptAndVerify(repository.cipher, source, temporary, name) { job.ensureActive() }
            }
            // The file must still be what it was, and everything in it must have been read.
            // A file deleted during the copy was still read completely, so it is kept.
            val after = runCatching { probe(context, item) }.getOrNull()
            if (after != null && after != expected) return Outcome.NOT_READY
            if (expected.fileLength >= 0 && expected.fileLength != result.plainBytes) return Outcome.NOT_READY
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
            return Outcome.COPIED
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
