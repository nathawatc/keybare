package io.github.nathawatc.keybare

import android.view.accessibility.AccessibilityNodeProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilityVirtualIdTest {
    @Test
    fun primaryAndSecondaryIdsRoundTripAndNeverCollideAcrossEpochs() {
        val seenPrimary = HashSet<Int>()
        val seenSecondary = HashSet<Int>()
        val epochs = listOf(0, 1, 42, 0x7FFF, 0x8000, 0x8001)

        for (epoch in epochs) {
            for (keyIndex in 0..53) {
                val pid = KeyboardAccessibilityProvider.encodePrimaryId(epoch, keyIndex)
                assertTrue(pid >= 0)
                assertNotEquals(AccessibilityNodeProvider.HOST_VIEW_ID, pid)
                assertFalse(KeyboardAccessibilityProvider.isSecondaryId(pid))
                assertEquals(epoch and 0x7FFF, KeyboardAccessibilityProvider.decodeEpoch(pid))
                assertEquals(keyIndex, KeyboardAccessibilityProvider.decodePrimaryKeyIndex(pid))
                if (epoch <= 0x7FFF) {
                    assertTrue(seenPrimary.add(pid))
                }

                for (secIndex in 0..10) {
                    val sid =
                        KeyboardAccessibilityProvider.encodeSecondaryId(epoch, keyIndex, secIndex)
                    assertTrue(sid >= 0)
                    assertNotEquals(AccessibilityNodeProvider.HOST_VIEW_ID, sid)
                    assertNotEquals(pid, sid)
                    assertTrue(KeyboardAccessibilityProvider.isSecondaryId(sid))
                    assertEquals(epoch and 0x7FFF, KeyboardAccessibilityProvider.decodeEpoch(sid))
                    assertEquals(
                        keyIndex,
                        KeyboardAccessibilityProvider.decodeSecondaryParentKey(sid)
                    )
                    assertEquals(secIndex, KeyboardAccessibilityProvider.decodeSecondaryIndex(sid))
                    if (epoch <= 0x7FFF) {
                        assertTrue(seenSecondary.add(sid))
                    }
                }
            }
        }
        assertTrue(seenPrimary.intersect(seenSecondary).isEmpty())
    }

    @Test
    fun epochWrapRemainsDistinguishableFromPriorEpoch() {
        val oldId = KeyboardAccessibilityProvider.encodePrimaryId(0x7FFF, 12)
        val wrappedId = KeyboardAccessibilityProvider.encodePrimaryId(0x8000, 12)
        assertNotEquals(oldId, wrappedId)
        assertEquals(0, KeyboardAccessibilityProvider.decodeEpoch(wrappedId))
    }
}
