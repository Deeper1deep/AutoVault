package com.deeper.autovault

import com.deeper.autovault.data.CopyRules
import com.deeper.autovault.data.MediaCandidate
import com.deeper.autovault.data.MediaKind
import com.deeper.autovault.data.SyncCursor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CopyRulesTest {
    private fun candidate(
        id: Long = 10,
        size: Long = 500,
        added: Long = 2_000,
        modified: Long = 2_000,
        path: String = "DCIM/Camera/",
        taken: Long? = null,
    ) = MediaCandidate(MediaKind.IMAGE, id, "IMG_$id.jpg", "image/jpeg", size, added, modified, taken, path)

    @Test
    fun newItemIsCopiedOnce() {
        val item = candidate()
        assertTrue(CopyRules.shouldCopy(item, 1_000, emptySet()))
        assertFalse(CopyRules.shouldCopy(item, 1_000, setOf(item.dedupeKey)))
    }

    @Test
    fun changedSizeOrDateIsANewItem() {
        val handled = setOf(candidate().dedupeKey)
        assertTrue(CopyRules.shouldCopy(candidate(size = 501), 1_000, handled))
        assertTrue(CopyRules.shouldCopy(candidate(modified = 2_001), 1_000, handled))
    }

    @Test
    fun oldEmptyAndRestoredItemsAreSkipped() {
        assertFalse(CopyRules.shouldCopy(candidate(added = 999), 1_000, emptySet()))
        assertFalse(CopyRules.shouldCopy(candidate(size = 0), 1_000, emptySet()))
        assertFalse(CopyRules.shouldCopy(candidate(path = "Pictures/AutoVault/"), 1_000, emptySet()))
        assertFalse(CopyRules.shouldCopy(candidate(path = "Movies/AutoVault"), 1_000, emptySet()))
        assertTrue(CopyRules.shouldCopy(candidate(path = "Pictures/AutoVaultOld/"), 1_000, emptySet()))
    }

    @Test
    fun cursorDoesNotPassAFailedItem() {
        val next = CopyRules.advance(
            SyncCursor(5, 1_500),
            done = listOf(candidate(id = 12, added = 3_000)),
            failed = listOf(candidate(id = 11, added = 2_500)),
        )
        assertEquals(SyncCursor(12, 2_500), next)
    }

    @Test
    fun queryNeverReachesBeforeTheBaseline() {
        assertEquals(1_000, CopyRules.queryFloor(1_000, SyncCursor(0, 1_500)))
        val late = 1_000 + CopyRules.LOOKBACK_SECONDS * 3
        assertEquals(late - CopyRules.LOOKBACK_SECONDS, CopyRules.queryFloor(1_000, SyncCursor(0, late)))
    }

    @Test
    fun dateTakenFallsBackToDateAdded() {
        assertEquals(2_000_000, candidate().effectiveDateTaken)
        assertEquals(1_234, candidate(taken = 1_234).effectiveDateTaken)
    }
}
