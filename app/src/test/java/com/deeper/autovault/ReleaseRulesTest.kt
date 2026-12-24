package com.deeper.autovault

import com.deeper.autovault.update.ReleaseRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseRulesTest {
    @Test
    fun versions() {
        assertTrue(ReleaseRules.isNewer("v1.1.0", "1.0.0"))
        assertTrue(ReleaseRules.isNewer("v1.10.0", "1.9.9"))
        assertFalse(ReleaseRules.isNewer("v1.1.0", "1.1.0"))
        assertFalse(ReleaseRules.isNewer("v1.1", "1.1.0"))
        assertFalse(ReleaseRules.isNewer("v1.0.9", "1.1.0"))
        assertFalse(ReleaseRules.isNewer("nightly", "1.0.0"))
    }

    @Test
    fun checksumLine() {
        val hash = "a".repeat(64)
        assertEquals(hash, ReleaseRules.sha256("Notes\r\nsha256: ${hash.uppercase()}\r\nmore"))
        assertNull(ReleaseRules.sha256("no checksum here"))
        assertNull(ReleaseRules.sha256("sha256: abc"))
    }

    @Test
    fun onlyOurReleaseDownloadsAreTrusted() {
        assertTrue(ReleaseRules.isTrustedDownload("https://github.com/Deeper1deep/AutoVault/releases/download/v1/a.apk"))
        assertFalse(ReleaseRules.isTrustedDownload("https://example.com/a.apk"))
        assertFalse(ReleaseRules.isTrustedDownload("http://github.com/Deeper1deep/AutoVault/releases/download/v1/a.apk"))
    }
}
