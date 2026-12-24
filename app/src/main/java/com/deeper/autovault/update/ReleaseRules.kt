package com.deeper.autovault.update

data class Release(
    val version: String,
    val notes: String,
    val apkUrl: String,
    val apkName: String,
    val apkSize: Long,
    val sha256: String?,
)

object ReleaseRules {
    private const val DOWNLOAD_PREFIX = "https://github.com/Deeper1deep/AutoVault/releases/download/"

    /** "v1.2.0" or "1.2" to numbers; null if it is not a plain version. */
    fun parts(version: String): List<Int>? {
        val pieces = version.trim().removePrefix("v").removePrefix("V").split('.')
        return pieces.map { it.toIntOrNull() ?: return null }
    }

    fun isNewer(candidate: String, installed: String): Boolean {
        val new = parts(candidate) ?: return false
        val old = parts(installed) ?: return false
        for (i in 0 until maxOf(new.size, old.size)) {
            val difference = new.getOrElse(i) { 0 } - old.getOrElse(i) { 0 }
            if (difference != 0) return difference > 0
        }
        return false
    }

    fun sha256(body: String): String? =
        Regex("""(?im)^[ \t>*`-]*sha256[ \t]*:[ \t`]*([0-9a-f]{64})\b""").find(body)?.groupValues?.get(1)?.lowercase()

    fun isTrustedDownload(url: String): Boolean = url.startsWith(DOWNLOAD_PREFIX) && ".." !in url
}
