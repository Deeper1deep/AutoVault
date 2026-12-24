package com.deeper.autovault.data

/** One look at a media item: what MediaStore says and how long the file really is. */
data class Probe(
    val mediaStoreSize: Long,
    /** -1 when the system does not say. */
    val fileLength: Long,
    val dateModified: Long,
    val pending: Boolean,
)

/** Decides whether a file is finished, so a half-recorded video is never stored as a copy. */
object StabilityRules {
    const val SETTLE_MS = 3_000L

    /** An unreadable video younger than this is assumed to be still recording. */
    const val RECORDING_WINDOW_SECONDS = 10L * 60

    fun isStable(first: Probe, second: Probe): Boolean =
        !first.pending && !second.pending && second.mediaStoreSize > 0 && first == second

    fun mayStillBeRecording(readable: Boolean, dateModifiedSeconds: Long, nowSeconds: Long): Boolean =
        !readable && nowSeconds - dateModifiedSeconds < RECORDING_WINDOW_SECONDS
}
