package com.deeper.autovault.data

import androidx.room.withTransaction
import com.deeper.autovault.capture.CopyVerifier
import com.deeper.autovault.crypto.ChunkedCipher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * The one way a file enters the vault: its record first, marked pending, then the file,
 * then the record is completed. A process that dies anywhere in between leaves a pending
 * record that [Reconciler] resolves on the next start.
 */
class VaultWriter(
    private val database: VaultDatabase,
    private val cipher: ChunkedCipher,
    private val directory: File,
) {
    /**
     * Returns the stored item, or null if [accept] turned the encrypted result down.
     * [handled] is noted in the copy ledger together with the completion.
     */
    suspend fun write(
        item: VaultItem,
        input: InputStream,
        handled: HandledEntry?,
        onChunk: () -> Unit = {},
        accept: suspend (CopyVerifier.Verified) -> Boolean = { true },
    ): VaultItem? {
        val dao = database.dao()
        val temporary = File(directory, "${item.fileName}.tmp")
        val target = File(directory, item.fileName)
        // Not cancellable, so that the id is never lost once the row exists.
        val versioned = item.copy(formatVersion = ChunkedCipher.FORMAT_CURRENT)
        val id = withContext(NonCancellable) {
            dao.insert(versioned.copy(id = 0, state = ItemState.PENDING, iv = ByteArray(0)))
        }
        var saved = false
        try {
            val result = CopyVerifier.encryptAndVerify(cipher, input, temporary, item.fileName, onChunk)
            if (!accept(result)) return null
            if (!temporary.renameTo(target)) throw IOException("Could not finish the encrypted file")
            val stored = versioned.copy(
                id = id,
                state = ItemState.COMPLETE,
                iv = result.iv,
                sizeBytes = result.plainBytes,
                contentHash = result.sha256,
            )
            withContext(NonCancellable) {
                database.withTransaction {
                    handled?.let { dao.markHandled(it) }
                    dao.complete(id, result.iv, result.plainBytes, result.sha256)
                }
                saved = true
            }
            return stored
        } finally {
            if (!saved) {
                withContext(NonCancellable) {
                    temporary.delete()
                    target.delete()
                    dao.delete(id)
                }
            }
        }
    }
}
