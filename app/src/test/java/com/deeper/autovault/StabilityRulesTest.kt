package com.deeper.autovault

import com.deeper.autovault.data.Probe
import com.deeper.autovault.data.StabilityRules
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StabilityRulesTest {
    private val probe = Probe(mediaStoreSize = 100, fileLength = 100, dateModified = 5, pending = false)

    @Test
    fun onlyAnUnchangedFinishedFileIsStable() {
        assertTrue(StabilityRules.isStable(probe, probe))
        assertFalse(StabilityRules.isStable(probe, probe.copy(fileLength = 150)))
        assertFalse(StabilityRules.isStable(probe, probe.copy(mediaStoreSize = 150)))
        assertFalse(StabilityRules.isStable(probe, probe.copy(dateModified = 6)))
        assertFalse(StabilityRules.isStable(probe.copy(pending = true), probe.copy(pending = true)))
        assertFalse(StabilityRules.isStable(probe.copy(mediaStoreSize = 0), probe.copy(mediaStoreSize = 0)))
    }

    @Test
    fun unreadableRecentVideoIsLeftForLater() {
        assertTrue(StabilityRules.mayStillBeRecording(readable = false, 1_000, 1_100))
        assertFalse(StabilityRules.mayStillBeRecording(readable = false, 1_000, 2_000))
        assertFalse(StabilityRules.mayStillBeRecording(readable = true, 1_000, 1_001))
    }
}
