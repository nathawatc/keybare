package io.github.nathawatc.keybare

import kotlin.math.abs
import kotlin.math.hypot

/** Single-pointer touch state machine mode. */
enum class TouchMode {
    IDLE,
    PRESSED,
    LONG_PRESS_PANEL,
    SPACE_CURSOR_DRAG,
    DELETE_SWIPE,
    CANCELLED,
}

/** Identifies a scheduled long-press or backspace-repeat callback against current state. */
data class TimerToken(
    val generation: Int,
    val layoutEpoch: Int,
    val pointerId: Int,
    val keyIndex: Int,
)

/** Callbacks invoked by [TouchStateMachine] on the main thread. */
interface TouchCallbacks {
    fun scheduleLongPress(token: TimerToken, delayMs: Long)
    fun cancelLongPress()
    fun scheduleBackspaceRepeat(token: TimerToken, delayMs: Long)
    fun cancelBackspaceRepeat()
    fun onPrimaryKey(keyIndex: Int)
    fun onSecondaryKey(keyIndex: Int, secondaryIndex: Int)
    fun onDelete(): Boolean
    fun onSpaceCursorStep(direction: Int): Boolean
    fun onSpaceCursorDragEnd()
    fun onDeleteSwipeStep(direction: Int): Boolean
    fun onDeleteSwipeEnd(commit: Boolean)
    fun openSecondaryPanel(keyIndex: Int): Int
    fun findSecondaryIndex(x: Float): Int
    fun onVisualStateChanged(oldKey: Int, newKey: Int, panelChanged: Boolean)
}

/**
 * Deterministic touch state machine with two-finger rollover typing:
 * a second finger down while a primary key is pressed commits the first key in press order
 * and begins tracking the new finger, while an open secondary panel or space cursor drag
 * cancels without committing on a second finger.
 */
class TouchStateMachine(
    private val callbacks: TouchCallbacks,
    private var moveHysteresisPx: Float = DEFAULT_HYSTERESIS_PX,
    private var spaceDragThresholdPx: Float = DEFAULT_SPACE_THRESHOLD_PX,
    private var spaceStepPx: Float = DEFAULT_SPACE_STEP_PX,
    private var deleteDragThresholdPx: Float = DEFAULT_SPACE_THRESHOLD_PX,
    private var deleteStepPx: Float = DEFAULT_SPACE_STEP_PX,
    private val longPressTimeoutMs: Long = DEFAULT_LONG_PRESS_MS,
    private val initialBackspaceDelayMs: Long = DEFAULT_BACKSPACE_INITIAL_DELAY_MS,
    private val repeatIntervalMs: Long = DEFAULT_BACKSPACE_REPEAT_INTERVAL_MS,
) {
    var mode: TouchMode = TouchMode.IDLE
        private set

    var activeKeyIndex: Int = -1
        private set

    var selectedSecondaryIndex: Int = -1
        private set

    var activePointerId: Int = -1
        private set

    private var spaceSwipeEnabled: Boolean = true

    private var deleteSwipeEnabled: Boolean = true

    private var downX: Float = 0f
    private var downY: Float = 0f
    private var lastDragX: Float = 0f
    private var repeatDispatched: Boolean = false
    private var spaceMovementEnabled: Boolean = true
    private var deleteMovementEnabled: Boolean = true
    private var currentGeneration: Int = 0
    private var currentLayoutEpoch: Int = 0

    fun setGestureConfig(spaceSwipe: Boolean, deleteSwipe: Boolean) {
        spaceSwipeEnabled = spaceSwipe
        deleteSwipeEnabled = deleteSwipe
    }

    fun setDensityThresholds(
        moveHysteresisPx: Float,
        spaceDragThresholdPx: Float,
        spaceStepPx: Float,
        deleteDragThresholdPx: Float,
        deleteStepPx: Float,
    ) {
        this.moveHysteresisPx = moveHysteresisPx
        this.spaceDragThresholdPx = spaceDragThresholdPx
        this.spaceStepPx = spaceStepPx
        this.deleteDragThresholdPx = deleteDragThresholdPx
        this.deleteStepPx = deleteStepPx
    }

    fun onDown(
        pointerId: Int,
        x: Float,
        y: Float,
        spec: LayoutSpec,
        geometry: LayoutGeometry,
        generation: Int,
        layoutEpoch: Int,
    ) {
        currentGeneration = generation
        currentLayoutEpoch = layoutEpoch

        if (!geometry.isUsable) {
            cancelActiveGesture(enterCancelled = false)
            return
        }

        if (mode != TouchMode.IDLE) {
            cancelActiveGesture(enterCancelled = false)
        }

        val key = geometry.findKeyAt(x, y)
        if (key < 0 || key >= spec.keyCount || spec.kind(key) == LayoutSpec.KEY_NOOP) {
            return
        }

        mode = TouchMode.PRESSED
        activePointerId = pointerId
        activeKeyIndex = key
        selectedSecondaryIndex = -1
        downX = x
        downY = y
        lastDragX = x
        repeatDispatched = false
        spaceMovementEnabled = true
        deleteMovementEnabled = true

        callbacks.onVisualStateChanged(-1, key, false)
        scheduleTimersForKey(key, spec)
    }

    /**
     * Handles an additional finger touching down: commits an active pressed primary key
     * cleanly in press order and prepares for tracking the new finger, while canceling
     * any open secondary panel or space cursor drag without committing.
     */
    fun prepareForRollover(spec: LayoutSpec): Boolean = when (mode) {
        TouchMode.IDLE -> true
        TouchMode.CANCELLED -> false
        TouchMode.LONG_PRESS_PANEL, TouchMode.SPACE_CURSOR_DRAG, TouchMode.DELETE_SWIPE -> {
            cancelActiveGesture(enterCancelled = true)
            false
        }

        TouchMode.PRESSED -> {
            cancelTimers()
            val key = activeKeyIndex
            val alreadyRepeated = repeatDispatched
            mode = TouchMode.IDLE
            activePointerId = -1
            activeKeyIndex = -1
            selectedSecondaryIndex = -1
            repeatDispatched = false
            spaceMovementEnabled = true
            callbacks.onVisualStateChanged(key, -1, false)
            commitPressedKey(key, alreadyRepeated, spec)
            true
        }
    }

    fun onMove(
        pointerId: Int,
        x: Float,
        y: Float,
        spec: LayoutSpec,
        geometry: LayoutGeometry,
    ) {
        if (mode == TouchMode.IDLE || mode == TouchMode.CANCELLED || pointerId != activePointerId) {
            return
        }

        when (mode) {
            TouchMode.PRESSED -> handleMoveWhilePressed(x, y, spec, geometry)
            TouchMode.LONG_PRESS_PANEL -> {
                val sec = callbacks.findSecondaryIndex(x)
                if (sec != selectedSecondaryIndex) {
                    selectedSecondaryIndex = sec
                    callbacks.onVisualStateChanged(activeKeyIndex, activeKeyIndex, true)
                }
            }

            TouchMode.SPACE_CURSOR_DRAG -> handleMoveWhileSpaceDragging(x)
            TouchMode.DELETE_SWIPE -> handleMoveWhileDeleteSwiping(x)
            TouchMode.IDLE, TouchMode.CANCELLED -> Unit
        }
    }

    fun onUp(pointerId: Int, isLastPointerUp: Boolean, spec: LayoutSpec) {
        if (mode == TouchMode.CANCELLED) {
            if (isLastPointerUp) {
                mode = TouchMode.IDLE
                activePointerId = -1
            }
            return
        }
        if (mode == TouchMode.IDLE) {
            return
        }
        if (pointerId != activePointerId) {
            if (isLastPointerUp) {
                reset()
            }
            return
        }

        cancelTimers()
        val prevMode = mode
        val key = activeKeyIndex
        val sec = selectedSecondaryIndex
        val alreadyRepeated = repeatDispatched

        mode = TouchMode.IDLE
        activePointerId = -1
        activeKeyIndex = -1
        selectedSecondaryIndex = -1
        repeatDispatched = false
        spaceMovementEnabled = true
        deleteMovementEnabled = true
        callbacks.onVisualStateChanged(key, -1, prevMode == TouchMode.LONG_PRESS_PANEL)

        when (prevMode) {
            TouchMode.PRESSED -> commitPressedKey(key, alreadyRepeated, spec)

            TouchMode.LONG_PRESS_PANEL -> {
                if (key in 0 until spec.keyCount && sec >= 0) {
                    callbacks.onSecondaryKey(key, sec)
                }
            }

            TouchMode.SPACE_CURSOR_DRAG -> callbacks.onSpaceCursorDragEnd()
            TouchMode.DELETE_SWIPE -> callbacks.onDeleteSwipeEnd(commit = true)
            TouchMode.IDLE, TouchMode.CANCELLED -> Unit
        }
    }

    private fun commitPressedKey(key: Int, alreadyRepeated: Boolean, spec: LayoutSpec) {
        if (key in 0 until spec.keyCount) {
            if (spec.kind(key) == LayoutSpec.KEY_DELETE) {
                if (!alreadyRepeated) {
                    callbacks.onDelete()
                }
            } else {
                callbacks.onPrimaryKey(key)
            }
        }
    }

    fun onCancel() {
        cancelActiveGesture(enterCancelled = false)
    }

    fun reset() {
        cancelActiveGesture(enterCancelled = false)
    }

    fun onLongPressTimeout(token: TimerToken) {
        if (mode != TouchMode.PRESSED ||
            token.generation != currentGeneration ||
            token.layoutEpoch != currentLayoutEpoch ||
            token.pointerId != activePointerId ||
            token.keyIndex != activeKeyIndex
        ) {
            return
        }
        val initialSecondary = callbacks.openSecondaryPanel(activeKeyIndex)
        if (initialSecondary < 0) return
        mode = TouchMode.LONG_PRESS_PANEL
        selectedSecondaryIndex = initialSecondary
        callbacks.onVisualStateChanged(activeKeyIndex, activeKeyIndex, true)
    }

    fun onBackspaceRepeatTick(token: TimerToken) {
        if (mode != TouchMode.PRESSED ||
            token.generation != currentGeneration ||
            token.layoutEpoch != currentLayoutEpoch ||
            token.pointerId != activePointerId ||
            token.keyIndex != activeKeyIndex
        ) {
            return
        }
        repeatDispatched = true
        val accepted = callbacks.onDelete()
        if (accepted) {
            callbacks.scheduleBackspaceRepeat(token, repeatIntervalMs)
        } else {
            callbacks.cancelBackspaceRepeat()
        }
    }

    private fun handleMoveWhilePressed(
        x: Float,
        y: Float,
        spec: LayoutSpec,
        geometry: LayoutGeometry,
    ) {
        if (spaceSwipeEnabled &&
            activeKeyIndex in 0 until spec.keyCount &&
            spec.kind(activeKeyIndex) == LayoutSpec.KEY_SPACE &&
            abs(x - downX) >= spaceDragThresholdPx
        ) {
            cancelTimers()
            mode = TouchMode.SPACE_CURSOR_DRAG
            lastDragX = downX
            spaceMovementEnabled = true
            handleMoveWhileSpaceDragging(x)
            return
        }

        if (deleteSwipeEnabled &&
            activeKeyIndex in 0 until spec.keyCount &&
            spec.kind(activeKeyIndex) == LayoutSpec.KEY_DELETE &&
            (downX - x) >= deleteDragThresholdPx
        ) {
            cancelTimers()
            mode = TouchMode.DELETE_SWIPE
            lastDragX = downX
            deleteMovementEnabled = true
            handleMoveWhileDeleteSwiping(x)
            return
        }

        if (hypot((x - downX).toDouble(), (y - downY).toDouble()) <= moveHysteresisPx) {
            return
        }

        val hitKey = geometry.findKeyAt(x, y)
        if (hitKey == activeKeyIndex) {
            return
        }

        cancelTimers()
        val oldKey = activeKeyIndex
        repeatDispatched = false
        if (hitKey < 0 || hitKey >= spec.keyCount || spec.kind(hitKey) == LayoutSpec.KEY_NOOP) {
            activeKeyIndex = -1
            mode = TouchMode.CANCELLED
            callbacks.onVisualStateChanged(oldKey, -1, false)
            return
        }

        activeKeyIndex = hitKey
        downX = x
        downY = y
        lastDragX = x
        callbacks.onVisualStateChanged(oldKey, hitKey, false)
        scheduleTimersForKey(hitKey, spec)
    }

    private fun handleMoveWhileSpaceDragging(x: Float) {
        while (spaceMovementEnabled && abs(x - lastDragX) >= spaceStepPx) {
            val dir = if (x > lastDragX) 1 else -1
            lastDragX += dir * spaceStepPx
            if (!callbacks.onSpaceCursorStep(dir)) {
                spaceMovementEnabled = false
            }
        }
    }

    private fun handleMoveWhileDeleteSwiping(x: Float) {
        while (deleteMovementEnabled && abs(x - lastDragX) >= deleteStepPx) {
            val dir = if (x > lastDragX) 1 else -1
            lastDragX += dir * deleteStepPx
            if (!callbacks.onDeleteSwipeStep(dir)) {
                deleteMovementEnabled = false
            }
        }
    }

    private fun scheduleTimersForKey(key: Int, spec: LayoutSpec) {
        if (spec.isRepeatable(key)) {
            callbacks.scheduleBackspaceRepeat(
                TimerToken(currentGeneration, currentLayoutEpoch, activePointerId, key),
                initialBackspaceDelayMs,
            )
        } else if (spec.hasSecondaries(key) && spec.secondaryCount(key) > 0) {
            callbacks.scheduleLongPress(
                TimerToken(currentGeneration, currentLayoutEpoch, activePointerId, key),
                longPressTimeoutMs,
            )
        }
    }

    private fun cancelActiveGesture(enterCancelled: Boolean) {
        cancelTimers()
        val wasDraggingSpace = mode == TouchMode.SPACE_CURSOR_DRAG
        val wasDeleteSwiping = mode == TouchMode.DELETE_SWIPE
        val oldKey = activeKeyIndex
        val hadPanel = mode == TouchMode.LONG_PRESS_PANEL
        mode = if (enterCancelled) TouchMode.CANCELLED else TouchMode.IDLE
        if (!enterCancelled) {
            activePointerId = -1
        }
        activeKeyIndex = -1
        selectedSecondaryIndex = -1
        repeatDispatched = false
        spaceMovementEnabled = true
        deleteMovementEnabled = true
        if (wasDraggingSpace) {
            callbacks.onSpaceCursorDragEnd()
        }
        if (wasDeleteSwiping) {
            callbacks.onDeleteSwipeEnd(commit = false)
        }
        if (oldKey != -1 || hadPanel) {
            callbacks.onVisualStateChanged(oldKey, -1, hadPanel)
        }
    }

    private fun cancelTimers() {
        callbacks.cancelLongPress()
        callbacks.cancelBackspaceRepeat()
    }

    companion object {
        const val DEFAULT_HYSTERESIS_PX = 16f
        const val DEFAULT_SPACE_THRESHOLD_PX = 24f
        const val DEFAULT_SPACE_STEP_PX = 24f
        const val DEFAULT_LONG_PRESS_MS = 350L
        const val DEFAULT_BACKSPACE_INITIAL_DELAY_MS = 400L
        const val DEFAULT_BACKSPACE_REPEAT_INTERVAL_MS = 50L
    }
}
