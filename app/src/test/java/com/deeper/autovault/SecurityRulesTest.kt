package com.deeper.autovault

import com.deeper.autovault.security.LockRules
import com.deeper.autovault.security.PinHasher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityRulesTest {
    @Test
    fun onlyTheRightPinMatches() {
        val salt = PinHasher.newSalt()
        val hash = PinHasher.hash("123456", salt, 1_000)
        assertTrue(PinHasher.matches("123456", salt, 1_000, hash))
        assertFalse(PinHasher.matches("123457", salt, 1_000, hash))
        assertFalse(PinHasher.matches("123456", PinHasher.newSalt(), 1_000, hash))
    }

    @Test
    fun locksOnlyAfterThirtySecondsAway() {
        assertFalse(LockRules.shouldLock(null, 100_000))
        assertFalse(LockRules.shouldLock(100_000, 130_000))
        assertTrue(LockRules.shouldLock(100_000, 130_001))
    }

    @Test
    fun cooldownRunsOutAndRestartsAfterReboot() {
        assertEquals(0, LockRules.cooldownLeft(null, 5))
        assertEquals(20_000, LockRules.cooldownLeft(100_000, 110_000))
        assertEquals(0, LockRules.cooldownLeft(100_000, 200_000))
        assertEquals(LockRules.COOLDOWN_MS, LockRules.cooldownLeft(100_000, 5_000))
    }
}
