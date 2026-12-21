package io.github.nathawatc.keybare

import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.CoreMatchers.not
import org.hamcrest.CoreMatchers.notNullValue
import org.hamcrest.CoreMatchers.nullValue
import org.hamcrest.MatcherAssert.assertThat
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

        sm.onDown(0, qx, qy, spec, geometry, generation = 1, layoutEpoch = 1)
        assertThat(sm.mode, equalTo(TouchMode.PRESSED))
        assertThat(sm.activeKeyIndex, equalTo(qIdx))
        assertThat(cb.scheduledLongPress, notNullValue())

        // Small jitter within hysteresis keeps original key and does not cancel long press.
        sm.onMove(0, qx + 10f, qy, spec, geometry)
        assertThat(sm.activeKeyIndex, equalTo(qIdx))
        assertThat(cb.longPressCancelledCount, equalTo(0))

        sm.onUp(0, isLastPointerUp = true, spec)
        assertThat(sm.mode, equalTo(TouchMode.IDLE))
        assertThat(cb.primaryCommits, equalTo(listOf(qIdx)))
        assertThat(cb.longPressCancelledCount, equalTo(1))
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

        sm.onDown(0, qx, qy, spec, geometry, generation = 1, layoutEpoch = 1)
        sm.onMove(0, wx, wy, spec, geometry)
        assertThat(sm.mode, equalTo(TouchMode.PRESSED))
        assertThat(sm.activeKeyIndex, equalTo(wIdx))

        sm.onUp(0, isLastPointerUp = true, spec)
        assertThat(cb.primaryCommits, equalTo(listOf(wIdx)))

        // Slide outside interactive area -> cancels without commit.
        cb.primaryCommits.clear()
        sm.onDown(0, qx, qy, spec, geometry, generation = 1, layoutEpoch = 1)
        sm.onMove(0, 0f, qy, spec, geometry) // inside side padding -> outside hit area
        assertThat(sm.mode, equalTo(TouchMode.CANCELLED))
        sm.onUp(0, isLastPointerUp = true, spec)
        assertThat(sm.mode, equalTo(TouchMode.IDLE))
        assertThat(cb.primaryCommits.isEmpty(), equalTo(true))
    }

    @Test
    fun longPressOpensPanelSuppressesPrimaryAndCommitsSelectedSecondary() {
        val cb = FakeTouchCallbacks()
        val sm = TouchStateMachine(cb)
        val periodIdx = findKey(".")
        val px = (geometry.visualLeft(periodIdx) + geometry.visualRight(periodIdx)) * 0.5f
        val py = (geometry.visualTop(periodIdx) + geometry.visualBottom(periodIdx)) * 0.5f

        sm.onDown(0, px, py, spec, geometry, generation = 2, layoutEpoch = 3)
        val token = cb.scheduledLongPress!!
        sm.onLongPressTimeout(token)
        assertThat(sm.mode, equalTo(TouchMode.LONG_PRESS_PANEL))
        assertThat(sm.selectedSecondaryIndex, equalTo(0))

        cb.secondaryHitIndex = 2
        sm.onMove(0, px - 50f, py - 80f, spec, geometry)
        assertThat(sm.selectedSecondaryIndex, equalTo(2))

        sm.onUp(0, isLastPointerUp = true, spec)
        assertThat(sm.mode, equalTo(TouchMode.IDLE))
        assertThat(cb.primaryCommits.isEmpty(), equalTo(true))
        assertThat(cb.secondaryCommits, equalTo(listOf(periodIdx to 2)))
    }

    @Test
    fun backspaceShortTapRepeatAndRejectionStop() {
        val cb = FakeTouchCallbacks()
        val sm = TouchStateMachine(cb)
        val delIdx = (0 until spec.keyCount).first { spec.kind(it) == LayoutSpec.KEY_DELETE }
        val dx = (geometry.visualLeft(delIdx) + geometry.visualRight(delIdx)) * 0.5f
        val dy = (geometry.visualTop(delIdx) + geometry.visualBottom(delIdx)) * 0.5f

        // Short tap before first tick: deletes once on release.
        sm.onDown(0, dx, dy, spec, geometry, generation = 1, layoutEpoch = 1)
        sm.onUp(0, isLastPointerUp = true, spec)
        assertThat(cb.deleteCalls, equalTo(1))

        // Held repeat: deletes on ticks, does NOT delete again on release.
        cb.deleteCalls = 0
        sm.onDown(0, dx, dy, spec, geometry, generation = 1, layoutEpoch = 1)
        val token = cb.scheduledRepeat!!
        sm.onBackspaceRepeatTick(token)
        sm.onBackspaceRepeatTick(token)
        assertThat(cb.deleteCalls, equalTo(2))
        sm.onUp(0, isLastPointerUp = true, spec)
        assertThat(cb.deleteCalls, equalTo(2))

        // Rejected delete stops repeat immediately.
        cb.deleteCalls = 0
        cb.deleteReturn = false
        sm.onDown(0, dx, dy, spec, geometry, generation = 1, layoutEpoch = 1)
        val token2 = cb.scheduledRepeat!!
        cb.scheduledRepeat = null
        sm.onBackspaceRepeatTick(token2)
        assertThat(cb.deleteCalls, equalTo(1))
        assertThat(cb.scheduledRepeat, nullValue())
        sm.onUp(0, isLastPointerUp = true, spec)
        assertThat(cb.deleteCalls, equalTo(1))

        // Stale token after layoutEpoch or generation change is ignored.
        cb.deleteCalls = 0
        cb.deleteReturn = true
        sm.onDown(0, dx, dy, spec, geometry, generation = 5, layoutEpoch = 9)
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
        assertThat(cb.deleteCalls, equalTo(0))
    }

    @Test
    fun spaceTapCommitsSpaceAndDragSuppressesSpaceEvenOnFailure() {
        val cb = FakeTouchCallbacks()
        val sm = TouchStateMachine(cb, spaceDragThresholdPx = 20f, spaceStepPx = 20f)
        val spaceIdx = (0 until spec.keyCount).first { spec.kind(it) == LayoutSpec.KEY_SPACE }
        val sx = (geometry.visualLeft(spaceIdx) + geometry.visualRight(spaceIdx)) * 0.5f
        val sy = (geometry.visualTop(spaceIdx) + geometry.visualBottom(spaceIdx)) * 0.5f

        // Stationary tap commits space.
        sm.onDown(0, sx, sy, spec, geometry, generation = 1, layoutEpoch = 1)
        sm.onMove(0, sx + 10f, sy, spec, geometry)
        sm.onUp(0, isLastPointerUp = true, spec)
        assertThat(cb.primaryCommits, equalTo(listOf(spaceIdx)))
        assertThat(cb.spaceSteps.isEmpty(), equalTo(true))

        // Drag past threshold suppresses space commit even when movement fails.
        cb.primaryCommits.clear()
        cb.spaceStepReturn = false
        sm.onDown(0, sx, sy, spec, geometry, generation = 1, layoutEpoch = 1)
        sm.onMove(0, sx + 25f, sy, spec, geometry)
        assertThat(sm.mode, equalTo(TouchMode.SPACE_CURSOR_DRAG))
        assertThat(cb.spaceSteps, equalTo(listOf(1)))
        // Further movement after rejection does not emit more cursor steps.
        sm.onMove(0, sx + 75f, sy, spec, geometry)
        assertThat(cb.spaceSteps, equalTo(listOf(1)))

        sm.onUp(0, isLastPointerUp = true, spec)
        assertThat(sm.mode, equalTo(TouchMode.IDLE))
        assertThat(cb.primaryCommits.isEmpty(), equalTo(true))
        assertThat(cb.spaceDragEnds, equalTo(1))
    }

    @Test
    fun secondPointerCancelsOpenPanelAndSpaceDragWithoutCommit() {
        val cb = FakeTouchCallbacks()
        val sm = TouchStateMachine(cb, spaceDragThresholdPx = 20f, spaceStepPx = 20f)
        val qIdx = findKey("q")
        val qx = (geometry.visualLeft(qIdx) + geometry.visualRight(qIdx)) * 0.5f
        val qy = (geometry.visualTop(qIdx) + geometry.visualBottom(qIdx)) * 0.5f

        // Long press open -> second pointer cancels panel without committing.
        sm.onDown(0, qx, qy, spec, geometry, generation = 1, layoutEpoch = 1)
        sm.onLongPressTimeout(cb.scheduledLongPress!!)
        assertThat(sm.mode, equalTo(TouchMode.LONG_PRESS_PANEL))
        assertThat(sm.prepareForRollover(spec), equalTo(false))
        assertThat(sm.mode, equalTo(TouchMode.CANCELLED))
        sm.onUp(0, isLastPointerUp = false, spec)
        assertThat(sm.mode, equalTo(TouchMode.CANCELLED))
        sm.onUp(1, isLastPointerUp = true, spec)
        assertThat(sm.mode, equalTo(TouchMode.IDLE))
        assertThat(cb.primaryCommits.isEmpty(), equalTo(true))
        assertThat(cb.secondaryCommits.isEmpty(), equalTo(true))

        // Space drag -> second pointer down cancels drag and suppresses space commit.
        val spaceIdx = (0 until spec.keyCount).first { spec.kind(it) == LayoutSpec.KEY_SPACE }
        val sx = (geometry.visualLeft(spaceIdx) + geometry.visualRight(spaceIdx)) * 0.5f
        val sy = (geometry.visualTop(spaceIdx) + geometry.visualBottom(spaceIdx)) * 0.5f
        sm.onDown(0, sx, sy, spec, geometry, generation = 1, layoutEpoch = 1)
        sm.onMove(0, sx + 25f, sy, spec, geometry)
        assertThat(sm.mode, equalTo(TouchMode.SPACE_CURSOR_DRAG))
        assertThat(sm.prepareForRollover(spec), equalTo(false))
        assertThat(sm.mode, equalTo(TouchMode.CANCELLED))
        assertThat(cb.spaceDragEnds, equalTo(1))
        sm.onCancel()
        assertThat(sm.mode, equalTo(TouchMode.IDLE))
        assertThat(cb.primaryCommits.isEmpty(), equalTo(true))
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
        sm.onDown(0, qx, qy, spec, geometry, generation = 1, layoutEpoch = 1)
        assertThat(sm.prepareForRollover(spec), equalTo(true))
        assertThat(cb.primaryCommits, equalTo(listOf(qIdx)))
        sm.onDown(1, wx, wy, spec, geometry, generation = 1, layoutEpoch = 1)
        assertThat(sm.activePointerId, equalTo(1))
        assertThat(sm.activeKeyIndex, equalTo(wIdx))

        sm.onUp(0, isLastPointerUp = false, spec)
        assertThat(sm.mode, equalTo(TouchMode.PRESSED))
        assertThat(sm.activePointerId, equalTo(1))
        sm.onUp(1, isLastPointerUp = true, spec)
        assertThat(sm.mode, equalTo(TouchMode.IDLE))
        assertThat(cb.primaryCommits, equalTo(listOf(qIdx, wIdx)))

        // Reverse release + 3rd key while ptr 0 still held: q -> w (lift 1 first) -> e (lift 1, then lift 0).
        cb.primaryCommits.clear()
        sm.onDown(0, qx, qy, spec, geometry, generation = 1, layoutEpoch = 1)
        assertThat(sm.prepareForRollover(spec), equalTo(true))
        sm.onDown(1, wx, wy, spec, geometry, generation = 1, layoutEpoch = 1)
        sm.onUp(1, isLastPointerUp = false, spec)
        assertThat(sm.mode, equalTo(TouchMode.IDLE))
        assertThat(sm.activePointerId, equalTo(-1))
        assertThat(cb.primaryCommits, equalTo(listOf(qIdx, wIdx)))

        assertThat(sm.prepareForRollover(spec), equalTo(true))
        sm.onDown(1, ex, ey, spec, geometry, generation = 1, layoutEpoch = 1)
        sm.onUp(0, isLastPointerUp = false, spec)
        sm.onUp(1, isLastPointerUp = true, spec)
        assertThat(cb.primaryCommits, equalTo(listOf(qIdx, wIdx, eIdx)))
    }

    @Test
    fun deleteRolloverRespectsAlreadyRepeatedFlag() {
        val cb = FakeTouchCallbacks()
        val sm = TouchStateMachine(cb)
        val delIdx = (0 until spec.keyCount).first { spec.kind(it) == LayoutSpec.KEY_DELETE }
        val dx = (geometry.visualLeft(delIdx) + geometry.visualRight(delIdx)) * 0.5f
        val dy = (geometry.visualTop(delIdx) + geometry.visualBottom(delIdx)) * 0.5f

        // Rollover before repeat tick deletes once.
        sm.onDown(0, dx, dy, spec, geometry, generation = 1, layoutEpoch = 1)
        assertThat(sm.prepareForRollover(spec), equalTo(true))
        assertThat(cb.deleteCalls, equalTo(1))

        // Rollover after repeat tick does NOT dispatch an extra delete.
        cb.deleteCalls = 0
        sm.onDown(0, dx, dy, spec, geometry, generation = 1, layoutEpoch = 1)
        sm.onBackspaceRepeatTick(cb.scheduledRepeat!!)
        assertThat(cb.deleteCalls, equalTo(1))
        assertThat(sm.prepareForRollover(spec), equalTo(true))
        assertThat(cb.deleteCalls, equalTo(1))
    }

    @Test
    fun deleteSwipeStepsCommitsOnReleaseAndCancelsWithoutDeleting() {
        val cb = FakeTouchCallbacks()
        val sm = TouchStateMachine(cb, deleteDragThresholdPx = 20f, deleteStepPx = 20f)
        val delIdx = (0 until spec.keyCount).first { spec.kind(it) == LayoutSpec.KEY_DELETE }
        val dx = (geometry.visualLeft(delIdx) + geometry.visualRight(delIdx)) * 0.5f
        val dy = (geometry.visualTop(delIdx) + geometry.visualBottom(delIdx)) * 0.5f

        // Swipe left enters DELETE_SWIPE, cancels repeat timer, steps left/right, and commits on up.
        sm.onDown(0, dx, dy, spec, geometry, generation = 1, layoutEpoch = 1)
        assertThat(cb.scheduledRepeat, notNullValue())
        sm.onMove(0, dx - 45f, dy, spec, geometry)
        assertThat(sm.mode, equalTo(TouchMode.DELETE_SWIPE))
        assertThat(cb.repeatCancelledCount, equalTo(1))
        assertThat(cb.deleteSwipeSteps, equalTo(listOf(-1, -1)))
        sm.onMove(0, dx - 20f, dy, spec, geometry)
        assertThat(cb.deleteSwipeSteps, equalTo(listOf(-1, -1, 1)))
        sm.onUp(0, isLastPointerUp = true, spec)
        assertThat(sm.mode, equalTo(TouchMode.IDLE))
        assertThat(
            cb.deleteCalls,
            equalTo(0)
        ) // Must NOT issue extra single-char delete on release.
        assertThat(cb.deleteSwipeEnds, equalTo(listOf(true)))

        // Second pointer cancels active DELETE_SWIPE with commit = false.
        cb.deleteSwipeSteps.clear()
        cb.deleteSwipeEnds.clear()
        sm.onDown(0, dx, dy, spec, geometry, generation = 1, layoutEpoch = 1)
        sm.onMove(0, dx - 25f, dy, spec, geometry)
        assertThat(sm.mode, equalTo(TouchMode.DELETE_SWIPE))
        assertThat(sm.prepareForRollover(spec), equalTo(false))
        assertThat(sm.mode, equalTo(TouchMode.CANCELLED))
        assertThat(cb.deleteSwipeEnds, equalTo(listOf(false)))
        sm.onUp(0, isLastPointerUp = false, spec)
        sm.onUp(1, isLastPointerUp = true, spec)
        assertThat(sm.mode, equalTo(TouchMode.IDLE))
        assertThat(cb.deleteCalls, equalTo(0))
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
        sm.onDown(0, sx, sy, spec, geometry, generation = 1, layoutEpoch = 1)
        sm.onMove(0, sx + 40f, sy, spec, geometry)
        assertThat(sm.mode, equalTo(TouchMode.PRESSED))
        assertThat(cb.spaceSteps.isEmpty(), equalTo(true))
        sm.onUp(0, isLastPointerUp = true, spec)
        assertThat(cb.primaryCommits, equalTo(listOf(spaceIdx)))

        val delIdx = (0 until spec.keyCount).first { spec.kind(it) == LayoutSpec.KEY_DELETE }
        val dx = (geometry.visualLeft(delIdx) + geometry.visualRight(delIdx)) * 0.5f
        val dy = (geometry.visualTop(delIdx) + geometry.visualBottom(delIdx)) * 0.5f
        sm.onDown(0, dx, dy, spec, geometry, generation = 1, layoutEpoch = 1)
        sm.onMove(0, dx - 40f, dy, spec, geometry)
        assertThat(sm.mode, not(equalTo(TouchMode.DELETE_SWIPE)))
        assertThat(cb.deleteSwipeSteps.isEmpty(), equalTo(true))
        sm.onUp(0, isLastPointerUp = true, spec)
    }

    @Test
    fun languageKeyTapLongPressReleaseAndCancelBehavior() {
        val cb = FakeTouchCallbacks()
        val sm = TouchStateMachine(cb, moveHysteresisPx = 8f)
        val langIdx = (0 until spec.keyCount).single { spec.kind(it) == LayoutSpec.KEY_LANGUAGE }
        val lx = (geometry.visualLeft(langIdx) + geometry.visualRight(langIdx)) * 0.5f
        val ly = (geometry.visualTop(langIdx) + geometry.visualBottom(langIdx)) * 0.5f

        // 1. Normal tap commits primary language switch only.
        sm.onDown(0, lx, ly, spec, geometry, generation = 1, layoutEpoch = 1)
        assertThat(sm.mode, equalTo(TouchMode.PRESSED))
        assertThat(cb.scheduledLongPress, notNullValue())
        sm.onUp(0, isLastPointerUp = true, spec)
        assertThat(sm.mode, equalTo(TouchMode.IDLE))
        assertThat(cb.primaryCommits, equalTo(listOf(langIdx)))
        assertThat(cb.secondaryCommits.isEmpty(), equalTo(true))

        // 2. Long-press opens secondary popup and release commits Paste secondary instead of primary.
        cb.primaryCommits.clear()
        cb.secondaryCommits.clear()
        sm.onDown(0, lx, ly, spec, geometry, generation = 1, layoutEpoch = 1)
        val token = cb.scheduledLongPress!!
        sm.onLongPressTimeout(token)
        assertThat(sm.mode, equalTo(TouchMode.LONG_PRESS_PANEL))
        assertThat(sm.selectedSecondaryIndex, equalTo(0))
        sm.onUp(0, isLastPointerUp = true, spec)
        assertThat(sm.mode, equalTo(TouchMode.IDLE))
        assertThat(cb.primaryCommits.isEmpty(), equalTo(true))
        assertThat(cb.secondaryCommits, equalTo(listOf(langIdx to 0)))

        // 3. Cancellation while popup is open triggers neither primary nor secondary.
        cb.primaryCommits.clear()
        cb.secondaryCommits.clear()
        sm.onDown(0, lx, ly, spec, geometry, generation = 1, layoutEpoch = 1)
        sm.onLongPressTimeout(cb.scheduledLongPress!!)
        assertThat(sm.mode, equalTo(TouchMode.LONG_PRESS_PANEL))
        sm.onCancel()
        assertThat(sm.mode, equalTo(TouchMode.IDLE))
        assertThat(cb.primaryCommits.isEmpty(), equalTo(true))
        assertThat(cb.secondaryCommits.isEmpty(), equalTo(true))

        // 4. Rollover while popup is open cancels without triggering either action.
        sm.onDown(0, lx, ly, spec, geometry, generation = 1, layoutEpoch = 1)
        sm.onLongPressTimeout(cb.scheduledLongPress!!)
        assertThat(sm.prepareForRollover(spec), equalTo(false))
        assertThat(sm.mode, equalTo(TouchMode.CANCELLED))
        sm.onUp(0, isLastPointerUp = true, spec)
        assertThat(sm.mode, equalTo(TouchMode.IDLE))
        assertThat(cb.primaryCommits.isEmpty(), equalTo(true))
        assertThat(cb.secondaryCommits.isEmpty(), equalTo(true))

        // 5. Sliding outside bounds before long-press triggers neither action.
        sm.onDown(0, lx, ly, spec, geometry, generation = 1, layoutEpoch = 1)
        sm.onMove(0, 0f, ly, spec, geometry)
        assertThat(sm.mode, equalTo(TouchMode.CANCELLED))
        sm.onUp(0, isLastPointerUp = true, spec)
        assertThat(sm.mode, equalTo(TouchMode.IDLE))
        assertThat(cb.primaryCommits.isEmpty(), equalTo(true))
        assertThat(cb.secondaryCommits.isEmpty(), equalTo(true))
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

        override fun findSecondaryIndex(x: Float): Int = secondaryHitIndex

        override fun onVisualStateChanged(oldKey: Int, newKey: Int, panelChanged: Boolean) = Unit
    }
}
