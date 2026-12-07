package io.github.nathawatc.keybare

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchStateMachineTest {
    private val ref = ReferenceMetrics(1080, 2400, isLandscape = false)
    private val config = Config()
    private val spec = Layouts.EN_BASE
    private val geometry = LayoutGeometry.compute(spec, config, ref, 1080, 816)

    @Test
    fun primaryTapCommitsOnceAndHysteresisKeepsOriginalKey() {
        val cb = FakeTouchCallbacks()
        val sm = TouchStateMachine(cb, moveHysteresisPx = 16f)
        val qIdx = findKey("q")
        val qx = (geometry.visualLeft(qIdx) + geometry.visualRight(qIdx)) * 0.5f
        val qy = (geometry.visualTop(qIdx) + geometry.visualBottom(qIdx)) * 0.5f

        sm.onDown(0, 1, qx, qy, spec, geometry, generation = 1, layoutEpoch = 1)
        assertEquals(TouchMode.PRESSED, sm.mode)
        assertEquals(qIdx, sm.activeKeyIndex)
        assertTrue(cb.scheduledLongPress != null)

        // Small jitter within hysteresis keeps original key and does not cancel long press.
        sm.onMove(0, 1, qx + 10f, qy, spec, geometry)
        assertEquals(qIdx, sm.activeKeyIndex)
        assertEquals(0, cb.longPressCancelledCount)

        sm.onUp(0, isLastPointerUp = true, spec)
        assertEquals(TouchMode.IDLE, sm.mode)
        assertEquals(listOf(qIdx), cb.primaryCommits)
        assertEquals(1, cb.longPressCancelledCount)
    }

    @Test
    fun slidingToNeighborSwitchesKeyAndSlidingOutsideCancels() {
        val cb = FakeTouchCallbacks()
        val sm = TouchStateMachine(cb, moveHysteresisPx = 8f)
        val qIdx = findKey("q")
        val wIdx = findKey("w")
        val qx = (geometry.visualLeft(qIdx) + geometry.visualRight(qIdx)) * 0.5f
        val qy = (geometry.visualTop(qIdx) + geometry.visualBottom(qIdx)) * 0.5f
        val wx = (geometry.visualLeft(wIdx) + geometry.visualRight(wIdx)) * 0.5f
        val wy = (geometry.visualTop(wIdx) + geometry.visualBottom(wIdx)) * 0.5f

        sm.onDown(0, 1, qx, qy, spec, geometry, generation = 1, layoutEpoch = 1)
        sm.onMove(0, 1, wx, wy, spec, geometry)
        assertEquals(TouchMode.PRESSED, sm.mode)
        assertEquals(wIdx, sm.activeKeyIndex)

        sm.onUp(0, isLastPointerUp = true, spec)
        assertEquals(listOf(wIdx), cb.primaryCommits)

        // Slide outside interactive area -> cancels without commit.
        cb.primaryCommits.clear()
        sm.onDown(0, 1, qx, qy, spec, geometry, generation = 1, layoutEpoch = 1)
        sm.onMove(0, 1, 0f, qy, spec, geometry) // inside side padding -> outside hit area
        assertEquals(TouchMode.CANCELLED, sm.mode)
        sm.onUp(0, isLastPointerUp = true, spec)
        assertEquals(TouchMode.IDLE, sm.mode)
        assertTrue(cb.primaryCommits.isEmpty())
    }

    @Test
    fun longPressOpensPanelSuppressesPrimaryAndCommitsSelectedSecondary() {
        val cb = FakeTouchCallbacks()
        val sm = TouchStateMachine(cb)
        val periodIdx = findKey(".")
        val px = (geometry.visualLeft(periodIdx) + geometry.visualRight(periodIdx)) * 0.5f
        val py = (geometry.visualTop(periodIdx) + geometry.visualBottom(periodIdx)) * 0.5f

        sm.onDown(0, 1, px, py, spec, geometry, generation = 2, layoutEpoch = 3)
        val token = cb.scheduledLongPress!!
        sm.onLongPressTimeout(token)
        assertEquals(TouchMode.LONG_PRESS_PANEL, sm.mode)
        assertEquals(0, sm.selectedSecondaryIndex)

        cb.secondaryHitIndex = 2
        sm.onMove(0, 1, px - 50f, py - 80f, spec, geometry)
        assertEquals(2, sm.selectedSecondaryIndex)

        sm.onUp(0, isLastPointerUp = true, spec)
        assertEquals(TouchMode.IDLE, sm.mode)
        assertTrue(cb.primaryCommits.isEmpty())
        assertEquals(listOf(periodIdx to 2), cb.secondaryCommits)
    }

    @Test
    fun backspaceShortTapRepeatAndRejectionStop() {
        val cb = FakeTouchCallbacks()
        val sm = TouchStateMachine(cb)
        val delIdx = (0 until spec.keyCount).first { spec.kind(it) == LayoutSpec.KEY_DELETE }
        val dx = (geometry.visualLeft(delIdx) + geometry.visualRight(delIdx)) * 0.5f
        val dy = (geometry.visualTop(delIdx) + geometry.visualBottom(delIdx)) * 0.5f

        // Short tap before first tick: deletes once on release.
        sm.onDown(0, 1, dx, dy, spec, geometry, generation = 1, layoutEpoch = 1)
        sm.onUp(0, isLastPointerUp = true, spec)
        assertEquals(1, cb.deleteCalls)

        // Held repeat: deletes on ticks, does NOT delete again on release.
        cb.deleteCalls = 0
        sm.onDown(0, 1, dx, dy, spec, geometry, generation = 1, layoutEpoch = 1)
        val token = cb.scheduledRepeat!!
        sm.onBackspaceRepeatTick(token)
        sm.onBackspaceRepeatTick(token)
        assertEquals(2, cb.deleteCalls)
        sm.onUp(0, isLastPointerUp = true, spec)
        assertEquals(2, cb.deleteCalls)

        // Rejected delete stops repeat immediately.
        cb.deleteCalls = 0
        cb.deleteReturn = false
        sm.onDown(0, 1, dx, dy, spec, geometry, generation = 1, layoutEpoch = 1)
        val token2 = cb.scheduledRepeat!!
        cb.scheduledRepeat = null
        sm.onBackspaceRepeatTick(token2)
        assertEquals(1, cb.deleteCalls)
        assertEquals(null, cb.scheduledRepeat)
        sm.onUp(0, isLastPointerUp = true, spec)
        assertEquals(1, cb.deleteCalls)

        // Stale token after layoutEpoch or generation change is ignored.
        cb.deleteCalls = 0
        cb.deleteReturn = true
        sm.onDown(0, 1, dx, dy, spec, geometry, generation = 5, layoutEpoch = 9)
        sm.onBackspaceRepeatTick(
            TimerToken(
                generation = 5,
                layoutEpoch = 8,
                pointerId = 0,
                keyIndex = delIdx
            )
        )
        sm.onBackspaceRepeatTick(
            TimerToken(
                generation = 4,
                layoutEpoch = 9,
                pointerId = 0,
                keyIndex = delIdx
            )
        )
        assertEquals(0, cb.deleteCalls)
    }

    @Test
    fun spaceTapCommitsSpaceAndDragSuppressesSpaceEvenOnFailure() {
        val cb = FakeTouchCallbacks()
        val sm = TouchStateMachine(cb, spaceDragThresholdPx = 20f, spaceStepPx = 20f)
        val spaceIdx = (0 until spec.keyCount).first { spec.kind(it) == LayoutSpec.KEY_SPACE }
        val sx = (geometry.visualLeft(spaceIdx) + geometry.visualRight(spaceIdx)) * 0.5f
        val sy = (geometry.visualTop(spaceIdx) + geometry.visualBottom(spaceIdx)) * 0.5f

        // Stationary tap commits space.
        sm.onDown(0, 1, sx, sy, spec, geometry, generation = 1, layoutEpoch = 1)
        sm.onMove(0, 1, sx + 10f, sy, spec, geometry)
        sm.onUp(0, isLastPointerUp = true, spec)
        assertEquals(listOf(spaceIdx), cb.primaryCommits)
        assertTrue(cb.spaceSteps.isEmpty())

        // Drag past threshold suppresses space commit even when movement fails.
        cb.primaryCommits.clear()
        cb.spaceStepReturn = false
        sm.onDown(0, 1, sx, sy, spec, geometry, generation = 1, layoutEpoch = 1)
        sm.onMove(0, 1, sx + 25f, sy, spec, geometry)
        assertEquals(TouchMode.SPACE_CURSOR_DRAG, sm.mode)
        assertEquals(listOf(1), cb.spaceSteps)
        // Further movement after rejection does not emit more cursor steps.
        sm.onMove(0, 1, sx + 75f, sy, spec, geometry)
        assertEquals(listOf(1), cb.spaceSteps)

        sm.onUp(0, isLastPointerUp = true, spec)
        assertEquals(TouchMode.IDLE, sm.mode)
        assertTrue(cb.primaryCommits.isEmpty())
        assertEquals(1, cb.spaceDragEnds)
    }

    @Test
    fun secondPointerCancelsOpenPanelAndSpaceDragWithoutCommit() {
        val cb = FakeTouchCallbacks()
        val sm = TouchStateMachine(cb, spaceDragThresholdPx = 20f, spaceStepPx = 20f)
        val qIdx = findKey("q")
        val qx = (geometry.visualLeft(qIdx) + geometry.visualRight(qIdx)) * 0.5f
        val qy = (geometry.visualTop(qIdx) + geometry.visualBottom(qIdx)) * 0.5f

        // Long press open -> second pointer cancels panel without committing.
        sm.onDown(0, 1, qx, qy, spec, geometry, generation = 1, layoutEpoch = 1)
        sm.onLongPressTimeout(cb.scheduledLongPress!!)
        assertEquals(TouchMode.LONG_PRESS_PANEL, sm.mode)
        assertFalse(sm.prepareForRollover(spec))
        assertEquals(TouchMode.CANCELLED, sm.mode)
        sm.onUp(0, isLastPointerUp = false, spec)
        assertEquals(TouchMode.CANCELLED, sm.mode)
        sm.onUp(1, isLastPointerUp = true, spec)
        assertEquals(TouchMode.IDLE, sm.mode)
        assertTrue(cb.primaryCommits.isEmpty())
        assertTrue(cb.secondaryCommits.isEmpty())

        // Space drag -> second pointer down cancels drag and suppresses space commit.
        val spaceIdx = (0 until spec.keyCount).first { spec.kind(it) == LayoutSpec.KEY_SPACE }
        val sx = (geometry.visualLeft(spaceIdx) + geometry.visualRight(spaceIdx)) * 0.5f
        val sy = (geometry.visualTop(spaceIdx) + geometry.visualBottom(spaceIdx)) * 0.5f
        sm.onDown(0, 1, sx, sy, spec, geometry, generation = 1, layoutEpoch = 1)
        sm.onMove(0, 1, sx + 25f, sy, spec, geometry)
        assertEquals(TouchMode.SPACE_CURSOR_DRAG, sm.mode)
        assertFalse(sm.prepareForRollover(spec))
        assertEquals(TouchMode.CANCELLED, sm.mode)
        assertEquals(1, cb.spaceDragEnds)
        sm.onCancel()
        assertEquals(TouchMode.IDLE, sm.mode)
        assertTrue(cb.primaryCommits.isEmpty())
    }

    @Test
    fun twoFingerRolloverCommitsInPressOrderRegardlessOfLiftOrder() {
        val cb = FakeTouchCallbacks()
        val sm = TouchStateMachine(cb)
        val qIdx = findKey("q")
        val wIdx = findKey("w")
        val eIdx = findKey("e")
        val qx = (geometry.visualLeft(qIdx) + geometry.visualRight(qIdx)) * 0.5f
        val qy = (geometry.visualTop(qIdx) + geometry.visualBottom(qIdx)) * 0.5f
        val wx = (geometry.visualLeft(wIdx) + geometry.visualRight(wIdx)) * 0.5f
        val wy = (geometry.visualTop(wIdx) + geometry.visualBottom(wIdx)) * 0.5f
        val ex = (geometry.visualLeft(eIdx) + geometry.visualRight(eIdx)) * 0.5f
        val ey = (geometry.visualTop(eIdx) + geometry.visualBottom(eIdx)) * 0.5f

        // Alternating release: ptr 0 down (q) -> ptr 1 down (w) -> ptr 0 up -> ptr 1 up.
        sm.onDown(0, 1, qx, qy, spec, geometry, generation = 1, layoutEpoch = 1)
        assertTrue(sm.prepareForRollover(spec))
        assertEquals(listOf(qIdx), cb.primaryCommits)
        sm.onDown(1, 2, wx, wy, spec, geometry, generation = 1, layoutEpoch = 1)
        assertEquals(1, sm.activePointerId)
        assertEquals(wIdx, sm.activeKeyIndex)

        sm.onUp(0, isLastPointerUp = false, spec)
        assertEquals(TouchMode.PRESSED, sm.mode)
        assertEquals(1, sm.activePointerId)
        sm.onUp(1, isLastPointerUp = true, spec)
        assertEquals(TouchMode.IDLE, sm.mode)
        assertEquals(listOf(qIdx, wIdx), cb.primaryCommits)

        // Reverse release + 3rd key while ptr 0 still held: q -> w (lift 1 first) -> e (lift 1, then lift 0).
        cb.primaryCommits.clear()
        sm.onDown(0, 1, qx, qy, spec, geometry, generation = 1, layoutEpoch = 1)
        assertTrue(sm.prepareForRollover(spec))
        sm.onDown(1, 2, wx, wy, spec, geometry, generation = 1, layoutEpoch = 1)
        sm.onUp(1, isLastPointerUp = false, spec)
        assertEquals(TouchMode.IDLE, sm.mode)
        assertEquals(-1, sm.activePointerId)
        assertEquals(listOf(qIdx, wIdx), cb.primaryCommits)

        assertTrue(sm.prepareForRollover(spec))
        sm.onDown(1, 2, ex, ey, spec, geometry, generation = 1, layoutEpoch = 1)
        sm.onUp(0, isLastPointerUp = false, spec)
        sm.onUp(1, isLastPointerUp = true, spec)
        assertEquals(listOf(qIdx, wIdx, eIdx), cb.primaryCommits)
    }

    @Test
    fun deleteRolloverRespectsAlreadyRepeatedFlag() {
        val cb = FakeTouchCallbacks()
        val sm = TouchStateMachine(cb)
        val delIdx = (0 until spec.keyCount).first { spec.kind(it) == LayoutSpec.KEY_DELETE }
        val dx = (geometry.visualLeft(delIdx) + geometry.visualRight(delIdx)) * 0.5f
        val dy = (geometry.visualTop(delIdx) + geometry.visualBottom(delIdx)) * 0.5f

        // Rollover before repeat tick deletes once.
        sm.onDown(0, 1, dx, dy, spec, geometry, generation = 1, layoutEpoch = 1)
        assertTrue(sm.prepareForRollover(spec))
        assertEquals(1, cb.deleteCalls)

        // Rollover after repeat tick does NOT dispatch an extra delete.
        cb.deleteCalls = 0
        sm.onDown(0, 1, dx, dy, spec, geometry, generation = 1, layoutEpoch = 1)
        sm.onBackspaceRepeatTick(cb.scheduledRepeat!!)
        assertEquals(1, cb.deleteCalls)
        assertTrue(sm.prepareForRollover(spec))
        assertEquals(1, cb.deleteCalls)
    }

    @Test
    fun deleteSwipeStepsCommitsOnReleaseAndCancelsWithoutDeleting() {
        val cb = FakeTouchCallbacks()
        val sm = TouchStateMachine(cb, deleteDragThresholdPx = 20f, deleteStepPx = 20f)
        val delIdx = (0 until spec.keyCount).first { spec.kind(it) == LayoutSpec.KEY_DELETE }
        val dx = (geometry.visualLeft(delIdx) + geometry.visualRight(delIdx)) * 0.5f
        val dy = (geometry.visualTop(delIdx) + geometry.visualBottom(delIdx)) * 0.5f

        // Swipe left enters DELETE_SWIPE, cancels repeat timer, steps left/right, and commits on up.
        sm.onDown(0, 1, dx, dy, spec, geometry, generation = 1, layoutEpoch = 1)
        assertTrue(cb.scheduledRepeat != null)
        sm.onMove(0, 1, dx - 45f, dy, spec, geometry)
        assertEquals(TouchMode.DELETE_SWIPE, sm.mode)
        assertEquals(1, cb.repeatCancelledCount)
        assertEquals(listOf(-1, -1), cb.deleteSwipeSteps)
        sm.onMove(0, 1, dx - 20f, dy, spec, geometry)
        assertEquals(listOf(-1, -1, 1), cb.deleteSwipeSteps)
        sm.onUp(0, isLastPointerUp = true, spec)
        assertEquals(TouchMode.IDLE, sm.mode)
        assertEquals(0, cb.deleteCalls) // Must NOT issue extra single-char delete on release.
        assertEquals(listOf(true), cb.deleteSwipeEnds)

        // Second pointer cancels active DELETE_SWIPE with commit = false.
        cb.deleteSwipeSteps.clear()
        cb.deleteSwipeEnds.clear()
        sm.onDown(0, 1, dx, dy, spec, geometry, generation = 1, layoutEpoch = 1)
        sm.onMove(0, 1, dx - 25f, dy, spec, geometry)
        assertEquals(TouchMode.DELETE_SWIPE, sm.mode)
        assertFalse(sm.prepareForRollover(spec))
        assertEquals(TouchMode.CANCELLED, sm.mode)
        assertEquals(listOf(false), cb.deleteSwipeEnds)
        sm.onUp(0, isLastPointerUp = false, spec)
        sm.onUp(1, isLastPointerUp = true, spec)
        assertEquals(TouchMode.IDLE, sm.mode)
        assertEquals(0, cb.deleteCalls)
    }

    @Test
    fun gestureTogglesDisableSpaceAndDeleteSwipes() {
        val cb = FakeTouchCallbacks()
        val sm = TouchStateMachine(
            cb,
            moveHysteresisPx = 8f,
            spaceDragThresholdPx = 12f,
            spaceStepPx = 12f,
            deleteDragThresholdPx = 12f,
            deleteStepPx = 12f,
        )
        sm.setGestureConfig(spaceSwipe = false, deleteSwipe = false)

        val spaceIdx = (0 until spec.keyCount).first { spec.kind(it) == LayoutSpec.KEY_SPACE }
        val sx = (geometry.visualLeft(spaceIdx) + geometry.visualRight(spaceIdx)) * 0.5f
        val sy = (geometry.visualTop(spaceIdx) + geometry.visualBottom(spaceIdx)) * 0.5f
        sm.onDown(0, 1, sx, sy, spec, geometry, generation = 1, layoutEpoch = 1)
        sm.onMove(0, 1, sx + 40f, sy, spec, geometry)
        assertEquals(TouchMode.PRESSED, sm.mode)
        assertTrue(cb.spaceSteps.isEmpty())
        sm.onUp(0, isLastPointerUp = true, spec)
        assertEquals(listOf(spaceIdx), cb.primaryCommits)

        val delIdx = (0 until spec.keyCount).first { spec.kind(it) == LayoutSpec.KEY_DELETE }
        val dx = (geometry.visualLeft(delIdx) + geometry.visualRight(delIdx)) * 0.5f
        val dy = (geometry.visualTop(delIdx) + geometry.visualBottom(delIdx)) * 0.5f
        sm.onDown(0, 1, dx, dy, spec, geometry, generation = 1, layoutEpoch = 1)
        sm.onMove(0, 1, dx - 40f, dy, spec, geometry)
        assertNotEquals(TouchMode.DELETE_SWIPE, sm.mode)
        assertTrue(cb.deleteSwipeSteps.isEmpty())
        sm.onUp(0, isLastPointerUp = true, spec)
    }

    private fun findKey(output: String): Int =
        (0 until spec.keyCount).first { spec.primaryOutput(it) == output }

    private class FakeTouchCallbacks : TouchCallbacks {
        var scheduledLongPress: TimerToken? = null
        var longPressCancelledCount: Int = 0
        var scheduledRepeat: TimerToken? = null
        var repeatCancelledCount: Int = 0
        val primaryCommits = ArrayList<Int>()
        val secondaryCommits = ArrayList<Pair<Int, Int>>()
        var deleteCalls: Int = 0
        var deleteReturn: Boolean = true
        val spaceSteps = ArrayList<Int>()
        var spaceStepReturn: Boolean = true
        var spaceDragEnds: Int = 0
        val deleteSwipeSteps = ArrayList<Int>()
        var deleteSwipeStepReturn: Boolean = true
        val deleteSwipeEnds = ArrayList<Boolean>()
        var secondaryHitIndex: Int = 0

        override fun scheduleLongPress(token: TimerToken, delayMs: Long) {
            scheduledLongPress = token
        }

        override fun cancelLongPress() {
            if (scheduledLongPress != null) {
                longPressCancelledCount++
                scheduledLongPress = null
            }
        }

        override fun scheduleBackspaceRepeat(token: TimerToken, delayMs: Long) {
            scheduledRepeat = token
        }

        override fun cancelBackspaceRepeat() {
            if (scheduledRepeat != null) {
                repeatCancelledCount++
                scheduledRepeat = null
            }
        }

        override fun onPrimaryKey(keyIndex: Int) {
            primaryCommits.add(keyIndex)
        }

        override fun onSecondaryKey(keyIndex: Int, secondaryIndex: Int) {
            secondaryCommits.add(keyIndex to secondaryIndex)
        }

        override fun onDelete(): Boolean {
            deleteCalls++
            return deleteReturn
        }

        override fun onSpaceCursorStep(direction: Int): Boolean {
            spaceSteps.add(direction)
            return spaceStepReturn
        }

        override fun onSpaceCursorDragEnd() {
            spaceDragEnds++
        }

        override fun onDeleteSwipeStep(direction: Int): Boolean {
            deleteSwipeSteps.add(direction)
            return deleteSwipeStepReturn
        }

        override fun onDeleteSwipeEnd(commit: Boolean) {
            deleteSwipeEnds.add(commit)
        }

        override fun openSecondaryPanel(keyIndex: Int): Int = 0

        override fun findSecondaryIndex(keyIndex: Int, x: Float, y: Float): Int = secondaryHitIndex

        override fun onVisualStateChanged(oldKey: Int, newKey: Int, panelChanged: Boolean) = Unit
    }
}
