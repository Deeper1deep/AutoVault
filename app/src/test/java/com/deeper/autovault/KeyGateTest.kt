package com.deeper.autovault

import com.deeper.autovault.crypto.KeyGate
import com.deeper.autovault.crypto.KeyState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class KeyGateTest {
    private var created = 0
    private var recorded = 0

    private fun check(exists: Boolean, data: Boolean) = runBlocking {
        KeyGate({ exists }, { data }, { created++ }, { recorded++ }).check()
    }

    @Test
    fun aFreshInstallMakesAKey() {
        assertEquals(KeyState.READY, check(exists = false, data = false))
        assertEquals(1, created)
        assertEquals(1, recorded)
    }

    @Test
    fun aMissingKeyWithCopiesIsNeverReplaced() {
        assertEquals(KeyState.LOST, check(exists = false, data = true))
        assertEquals(0, created)
    }

    @Test
    fun anExistingKeyIsKept() {
        assertEquals(KeyState.READY, check(exists = true, data = true))
        assertEquals(0, created)
        assertEquals(1, recorded)
    }
}
