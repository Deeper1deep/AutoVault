package com.deeper.autovault.data

enum class MediaKind { IMAGE, VIDEO }

/** What makes two MediaStore rows "the same item". */
data class DedupeKey(
    val kind: MediaKind,
    val mediaStoreId: Long,
    val size: Long,
    val dateModified: Long,
)

data class MediaCandidate(
    val kind: MediaKind,
    val id: Long,
    val displayName: String,
    val mimeType: String,
    val size: Long,
    /** Seconds, as MediaStore stores it. */
    val dateAdded: Long,
    /** Seconds, as MediaStore stores it. */
    val dateModified: Long,
    /** Milliseconds, or null when unknown. */
    val dateTaken: Long?,
    val relativePath: String,
    val pending: Boolean = false,
) {
    val dedupeKey get() = DedupeKey(kind, id, size, dateModified)
    val effectiveDateTaken get() = dateTaken?.takeIf { it > 0 } ?: (dateAdded * 1000)
}

data class SyncCursor(val lastId: Long, val lastDateAdded: Long)

/** Pure decisions about what to copy; unit tested on the JVM. */
object CopyRules {
    /**
     * A camera can publish a file long after a newer one (it stays "pending" meanwhile),
     * so every pass looks this far back and relies on dedupe to skip what is already done.
     */
    const val LOOKBACK_SECONDS = 7L * 24 * 60 * 60

    fun restoreDirectory(kind: MediaKind): String =
        if (kind == MediaKind.IMAGE) "Pictures/AutoVault" else "Movies/AutoVault"

    /** Files that AutoVault itself restored must not be copied again. */
    fun isOwnRestore(relativePath: String): Boolean {
        val path = relativePath.trim('/') + "/"
        return MediaKind.entries.any { path.startsWith(restoreDirectory(it) + "/", ignoreCase = true) }
    }

    fun queryFloor(baselineSeconds: Long, cursor: SyncCursor): Long =
        maxOf(baselineSeconds, cursor.lastDateAdded - LOOKBACK_SECONDS)

    fun shouldCopy(candidate: MediaCandidate, baselineSeconds: Long, handled: Set<DedupeKey>): Boolean =
        candidate.size > 0 &&
            candidate.dateAdded >= baselineSeconds &&
            !isOwnRestore(candidate.relativePath) &&
            candidate.dedupeKey !in handled

    /** Moves the cursor forward, but never past an item that still needs a retry. */
    fun advance(cursor: SyncCursor, done: List<MediaCandidate>, failed: List<MediaCandidate>): SyncCursor {
        val lastId = maxOf(cursor.lastId, done.maxOfOrNull { it.id } ?: 0L)
        var lastDate = maxOf(cursor.lastDateAdded, done.maxOfOrNull { it.dateAdded } ?: 0L)
        failed.minOfOrNull { it.dateAdded }?.let { lastDate = minOf(lastDate, it) }
        return SyncCursor(lastId, lastDate)
    }
}
