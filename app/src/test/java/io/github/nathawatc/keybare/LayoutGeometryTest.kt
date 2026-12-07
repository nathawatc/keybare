package io.github.nathawatc.keybare

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutGeometryTest {
    private val allLayouts = listOf(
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

    @Test
    fun desiredHeightIsNonCircularAndClamped() {
        val ref = ReferenceMetrics(1080, 2400, isLandscape = false)
        assertEquals(816, computeDesiredKeyboardHeightPx(ref, Config(heightPercent = 34), 2000))
        assertEquals(480, computeDesiredKeyboardHeightPx(ref, Config(heightPercent = 20), 2000))
        assertEquals(1200, computeDesiredKeyboardHeightPx(ref, Config(heightPercent = 50), 2000))
        assertEquals(600, computeDesiredKeyboardHeightPx(ref, Config(heightPercent = 50), 600))
        assertEquals(0, computeDesiredKeyboardHeightPx(ref, Config(), 0))
    }

    @Test
    fun allLayoutsSatisfyInvariantsAcrossOddSizesAndConfigEndpoints() {
        val scenarios = listOf(
            ReferenceMetrics(1081, 2401, isLandscape = false) to Config(20, 50, 0, 0, 0),
            ReferenceMetrics(1081, 2401, isLandscape = false) to Config(50, 100, 8, 8, 12),
            ReferenceMetrics(721, 1281, isLandscape = false) to Config(34, 75, 4, 4, 6),
            ReferenceMetrics(2401, 1081, isLandscape = true) to Config(20, 50, 8, 8, 12),
            ReferenceMetrics(2401, 1081, isLandscape = true) to Config(50, 100, 0, 0, 0),
        )

        for ((ref, config) in scenarios) {
            val h = computeDesiredKeyboardHeightPx(ref, config, ref.referenceScreenHeightPx)
            val w = ref.referenceScreenWidthPx
            for (spec in allLayouts) {
                val geom = LayoutGeometry.compute(spec, config, ref, w, h)
                assertTrue("Expected usable geometry for ${spec.id} at ${w}x${h}", geom.isUsable)
                assertGeometryInvariants(spec, geom)
            }
        }
    }

    @Test
    fun unusableDimensionsReturnEmptyNonInteractiveGeometry() {
        val ref = ReferenceMetrics(1080, 2400, isLandscape = false)
        assertFalse(LayoutGeometry.compute(Layouts.TH_BASE, Config(), ref, 0, 500).isUsable)
        assertFalse(LayoutGeometry.compute(Layouts.TH_BASE, Config(), ref, 500, 0).isUsable)
        assertFalse(LayoutGeometry.compute(Layouts.TH_BASE, Config(), ref, 47, 500).isUsable)
        assertFalse(LayoutGeometry.compute(Layouts.TH_BASE, Config(), ref, 500, 19).isUsable)
        assertEquals(-1, LayoutGeometry.EMPTY.findKeyAt(10f, 10f))
    }

    @Test
    fun systemInsetsExcludeNavBarAndCutoutsFromInteractiveAndHitBounds() {
        val ref = ReferenceMetrics(1080, 2200, isLandscape = true)
        val config =
            Config(heightPercent = 40, sidePaddingPercent = 2, landscapeBottomPaddingPercent = 4)
        val kbH = computeDesiredKeyboardHeightPx(ref, config, 2000)
        val navInsetBottom = 72
        val cutoutLeft = 64
        val cutoutRight = 48
        val geom = LayoutGeometry.compute(
            spec = Layouts.EN_BASE,
            config = config,
            ref = ref,
            viewWidthPx = 2400,
            viewHeightPx = kbH + navInsetBottom,
            insetLeft = cutoutLeft,
            insetRight = cutoutRight,
            insetBottom = navInsetBottom,
        )
        assertTrue(geom.isUsable)
        assertTrue(geom.interactiveLeft >= cutoutLeft)
        assertTrue(geom.interactiveRight <= 2400 - cutoutRight)
        assertTrue(geom.interactiveBottom <= kbH)
        assertEquals(-1, geom.findKeyAt(20f, 100f))
        assertEquals(-1, geom.findKeyAt(2370f, 100f))
        assertEquals(-1, geom.findKeyAt(1200f, (kbH + 20).toFloat()))
        assertGeometryInvariants(Layouts.EN_BASE, geom)
    }

    @Test
    fun hitTargetNeverEntersSideOrBottomPaddingAndResolvesGapsDeterministically() {
        val ref = ReferenceMetrics(1080, 2400, isLandscape = false)
        val config = Config(
            heightPercent = 34,
            sidePaddingPercent = 5,
            portraitBottomPaddingPercent = 6,
        )
        val h = computeDesiredKeyboardHeightPx(ref, config, 2400)
        val geom = LayoutGeometry.compute(Layouts.EN_BASE, config, ref, 1080, h)
        assertTrue(geom.isUsable)

        // Left side padding (5% of 1080 = 54) and right side padding.
        assertEquals(54, geom.interactiveLeft)
        assertEquals(1026, geom.interactiveRight)
        assertEquals(-1, geom.findKeyAt(10f, 100f))
        assertEquals(-1, geom.findKeyAt(1050f, 100f))

        // Bottom padding (6% of 2400 = 144).
        assertEquals(h - 144, geom.interactiveBottom)
        assertEquals(-1, geom.findKeyAt(540f, (h - 10).toFloat()))
        assertEquals(-1, geom.findKeyAt(540f, geom.interactiveBottom.toFloat()))

        // Gap between keys 8 and 9 (equal widths on row 0): exact center tie breaks left-to-right to key 8.
        val k8Right = geom.visualRight(8)
        val k9Left = geom.visualLeft(9)
        assertTrue(k9Left > k8Right)
        val tieX =
            ((geom.visualLeft(8) + geom.visualRight(8)) + (geom.visualLeft(9) + geom.visualRight(9))) * 0.25f
        val centerY = (geom.visualTop(8) + geom.visualBottom(8)) * 0.5f
        assertEquals(8, geom.findKeyAt(tieX, centerY))
        assertEquals(9, geom.findKeyAt(tieX + 0.5f, centerY))
    }

    @Test
    fun calculationIsPureAndDeterministic() {
        val ref = ReferenceMetrics(1081, 2401, isLandscape = false)
        val config = Config(37, 82, 3, 2, 5)
        val a = LayoutGeometry.compute(Layouts.TH_BASE, config, ref, 1081, 888)
        val b = LayoutGeometry.compute(Layouts.TH_BASE, config, ref, 1081, 888)
        assertEquals(a.keyCount, b.keyCount)
        assertEquals(a.interactiveLeft, b.interactiveLeft)
        assertEquals(a.interactiveBottom, b.interactiveBottom)
        for (i in 0 until a.keyCount) {
            assertEquals(a.visualLeft(i), b.visualLeft(i))
            assertEquals(a.visualTop(i), b.visualTop(i))
            assertEquals(a.visualRight(i), b.visualRight(i))
            assertEquals(a.visualBottom(i), b.visualBottom(i))
            assertEquals(a.hitLeft(i), b.hitLeft(i))
            assertEquals(a.hitTop(i), b.hitTop(i))
            assertEquals(a.hitRight(i), b.hitRight(i))
            assertEquals(a.hitBottom(i), b.hitBottom(i))
            assertEquals(a.primaryLeft(i), b.primaryLeft(i))
            assertEquals(a.primaryTop(i), b.primaryTop(i))
            assertEquals(a.primaryRight(i), b.primaryRight(i))
            assertEquals(a.primaryBottom(i), b.primaryBottom(i))
            assertEquals(a.hintLeft(i), b.hintLeft(i))
            assertEquals(a.hintTop(i), b.hintTop(i))
            assertEquals(a.hintRight(i), b.hintRight(i))
            assertEquals(a.hintBottom(i), b.hintBottom(i))
        }
    }

    @Test
    fun hintedKeysCenterPrimaryIdenticallyAndHeadroomExcludesTouches() {
        val ref = ReferenceMetrics(1080, 2400, isLandscape = false)
        val config = Config()
        val kbH = computeDesiredKeyboardHeightPx(ref, config, 2400)
        val topOffset = 200
        val geom = LayoutGeometry.compute(
            spec = Layouts.EN_BASE,
            config = config,
            ref = ref,
            viewWidthPx = 1080,
            viewHeightPx = kbH + topOffset,
            topOffsetPx = topOffset,
        )
        assertTrue(geom.isUsable)
        assertEquals(topOffset, geom.interactiveTop)
        assertTrue(geom.visualTop(0) > topOffset)
        assertEquals(-1, geom.findKeyAt(100f, (topOffset - 1).toFloat()))
        assertTrue(
            geom.findKeyAt(
                (geom.visualLeft(0) + geom.visualRight(0)) * 0.5f,
                (geom.visualTop(0) + geom.visualBottom(0)) * 0.5f
            ) == 0
        )

        // Compare hinted key ('q') vs unhinted row-0 key ('a' on row 1 has same height or check symmetry).
        val qTopMargin = geom.primaryTop(0) - geom.visualTop(0)
        val qBottomMargin = geom.visualBottom(0) - geom.primaryBottom(0)
        assertEquals(qTopMargin, qBottomMargin)
        assertTrue(geom.hintRight(0) > (geom.visualLeft(0) + geom.visualRight(0)) / 2)
    }

    private fun assertGeometryInvariants(spec: LayoutSpec, geom: LayoutGeometry) {
        val n = geom.keyCount
        for (i in 0 until n) {
            // Visual bounds strictly inside interactive region and positive.
            assertTrue(geom.visualLeft(i) >= geom.interactiveLeft)
            assertTrue(geom.visualTop(i) >= geom.interactiveTop)
            assertTrue(geom.visualRight(i) <= geom.interactiveRight)
            assertTrue(geom.visualBottom(i) <= geom.interactiveBottom)
            assertTrue(geom.visualRight(i) - geom.visualLeft(i) >= LayoutGeometry.MIN_USABLE_KEY_PX)
            assertTrue(geom.visualBottom(i) - geom.visualTop(i) >= LayoutGeometry.MIN_USABLE_KEY_PX)

            // Hit bounds strictly clamped to interactive region.
            assertTrue(geom.hitLeft(i) >= geom.interactiveLeft)
            assertTrue(geom.hitTop(i) >= geom.interactiveTop)
            assertTrue(geom.hitRight(i) <= geom.interactiveRight)
            assertTrue(geom.hitBottom(i) <= geom.interactiveBottom)

            // Primary label bounds symmetrically centered inside visual rect.
            assertTrue(geom.primaryLeft(i) >= geom.visualLeft(i))
            assertTrue(geom.primaryTop(i) >= geom.visualTop(i))
            assertTrue(geom.primaryRight(i) <= geom.visualRight(i))
            assertTrue(geom.primaryBottom(i) <= geom.visualBottom(i))
            assertEquals(
                geom.primaryTop(i) - geom.visualTop(i),
                geom.visualBottom(i) - geom.primaryBottom(i)
            )
            assertTrue(geom.primaryRight(i) > geom.primaryLeft(i))
            assertTrue(geom.primaryBottom(i) > geom.primaryTop(i))

            // Hint label bounds sit in top-right quadrant inside visual bounds when present.
            if (spec.hintLabel(i) != null && geom.hintRight(i) > geom.hintLeft(i)) {
                assertTrue(geom.hintLeft(i) >= geom.visualLeft(i))
                assertTrue(geom.hintTop(i) >= geom.visualTop(i))
                assertTrue(geom.hintRight(i) <= geom.visualRight(i))
                assertTrue(geom.hintBottom(i) <= (geom.visualTop(i) + geom.visualBottom(i)) / 2)
            }

            // Visual rects never overlap.
            for (j in i + 1 until n) {
                val disjointX =
                    geom.visualRight(i) <= geom.visualLeft(j) || geom.visualRight(j) <= geom.visualLeft(
                        i
                    )
                val disjointY =
                    geom.visualBottom(i) <= geom.visualTop(j) || geom.visualBottom(j) <= geom.visualTop(
                        i
                    )
                assertTrue("Visual rects $i and $j overlap", disjointX || disjointY)
            }
        }
    }
}
