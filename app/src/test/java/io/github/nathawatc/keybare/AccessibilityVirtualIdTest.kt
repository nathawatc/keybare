package io.github.nathawatc.keybare

import android.view.accessibility.AccessibilityNodeProvider
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.CoreMatchers.not
import org.hamcrest.MatcherAssert.assertThat
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilityVirtualIdTest {
    @Test
    fun primaryAndSecondaryIdsRoundTripAndNeverCollideAcrossEpochs() {
        val seenPrimary = HashSet<Int>()
        val seenSecondary = HashSet<Int>()
        val epochs = listOf(0, 1, 42, 0x7FFF, 0x8000, 0x8001)

        for (epoch in epochs) {
            for (keyIndex in 0..63) {
                val pid = KeyboardAccessibilityProvider.encodePrimaryId(epoch, keyIndex)
                assertTrue(pid >= 0)
                assertThat(pid, not(equalTo(AccessibilityNodeProvider.HOST_VIEW_ID)))
                assertThat(KeyboardAccessibilityProvider.isSecondaryId(pid), equalTo(false))
                assertThat(
                    KeyboardAccessibilityProvider.decodeEpoch(pid),
                    equalTo(epoch and 0x7FFF),
                )
                assertThat(
                    KeyboardAccessibilityProvider.decodePrimaryKeyIndex(pid),
                    equalTo(keyIndex),
                )
                if (epoch <= 0x7FFF) {
                    assertThat(seenPrimary.add(pid), equalTo(true))
                }

                for (secIndex in 0..15) {
                    val sid =
                        KeyboardAccessibilityProvider.encodeSecondaryId(epoch, keyIndex, secIndex)
                    assertTrue(sid >= 0)
                    assertThat(sid, not(equalTo(AccessibilityNodeProvider.HOST_VIEW_ID)))
                    assertThat(sid, not(equalTo(pid)))
                    assertThat(KeyboardAccessibilityProvider.isSecondaryId(sid), equalTo(true))
                    assertThat(
                        KeyboardAccessibilityProvider.decodeEpoch(sid),
                        equalTo(epoch and 0x7FFF),
                    )
                    assertThat(
                        KeyboardAccessibilityProvider.decodeSecondaryParentKey(sid),
                        equalTo(keyIndex),
                    )
                    assertThat(
                        KeyboardAccessibilityProvider.decodeSecondaryIndex(sid),
                        equalTo(secIndex),
                    )
                    if (epoch <= 0x7FFF) {
                        assertThat(seenSecondary.add(sid), equalTo(true))
                    }
                }
            }
        }
        assertThat(seenPrimary.intersect(seenSecondary).isEmpty(), equalTo(true))
    }

    @Test
    fun allLayoutsFitWithinVirtualIdBitmasks() {
        val all24 = listOf(
            Layouts.EN_BASE,
            Layouts.EN_SHIFT,
            Layouts.EN_BASE_NUM,
            Layouts.EN_SHIFT_NUM,
            Layouts.EN_BASE_PLAIN,
            Layouts.EN_SHIFT_PLAIN,
            Layouts.EN_BASE_NUM_PLAIN,
            Layouts.EN_SHIFT_NUM_PLAIN,
            Layouts.TH_BASE,
            Layouts.TH_SHIFT,
            Layouts.TH_BASE_NUM,
            Layouts.TH_SHIFT_NUM,
            Layouts.SYM_BASE,
            Layouts.SYM_SHIFT,
            Layouts.SYM_SHIFT_ASCII,
            Layouts.NUM_PLAIN,
            Layouts.NUM_DECIMAL,
            Layouts.NUM_SIGNED,
            Layouts.NUM_DECIMAL_SIGNED,
            Layouts.NUM_PHONE,
            Layouts.NUM_PHONE_SYMBOLS,
            Layouts.NUM_DATE,
            Layouts.NUM_TIME,
            Layouts.NUM_DATETIME,
        )
        for (spec in all24) {
            assertTrue(
                "${spec.id} keyCount ${spec.keyCount} exceeds secondary parent mask (64)",
                spec.keyCount <= 64,
            )
            for (i in 0 until spec.keyCount) {
                assertTrue(
                    "${spec.id} key $i secondaryCount ${spec.secondaryCount(i)} exceeds mask (16)",
                    spec.secondaryCount(i) <= 16,
                )
            }
        }
    }

    @Test
    fun epochWrapRemainsDistinguishableFromPriorEpoch() {
        val oldId = KeyboardAccessibilityProvider.encodePrimaryId(0x7FFF, 12)
        val wrappedId = KeyboardAccessibilityProvider.encodePrimaryId(0x8000, 12)
        assertThat(wrappedId, not(equalTo(oldId)))
        assertThat(KeyboardAccessibilityProvider.decodeEpoch(wrappedId), equalTo(0))
    }
}
