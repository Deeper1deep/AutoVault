package com.deeper.autovault.data

import com.deeper.autovault.crypto.ChunkedCipher
import java.io.File

/**
 * Whether the vault already holds a file from a backup. MediaStore ids are local to one
 * phone, so only what travels with the file counts: name, size, date taken and content.
 */
class DuplicateFinder(
    private val dao: VaultDao,
    private val cipher: ChunkedCipher,
    private val directory: File,
) {
    /** Copies that could be the same file; only their content can settle it. */
    suspend fun candidates(name: String, size: Long, dateTaken: Long): List<VaultItem> =
        dao.lookalikes(name, size, dateTaken).filter { File(directory, it.fileName).exists() }

    suspend fun isAmong(candidates: List<VaultItem>, sha256: String): Boolean =
        candidates.any { hashOf(it) == sha256 }

    /** Older copies have no stored hash. An unreadable one matches nothing, so the import is kept. */
    private suspend fun hashOf(item: VaultItem): String? = item.contentHash ?: runCatching {
        ContentHash.of(cipher, File(directory, item.fileName), item.fileName, item.formatVersion)
    }.getOrNull()?.also { dao.setContentHash(item.id, it) }
}
