package io.github.nathawatc.keybare

import android.os.SystemClock
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import java.util.Locale
import android.icu.text.BreakIterator as IcuBreakIterator

/** Lifecycle state of the IME's editor binding. */
enum class SessionLifecycle {
    CREATED,
    INPUT_STARTED,
    VIEW_SHOWN,
    INPUT_FINISHING,
    DESTROYED,
}

/** Classified outcome of an editor read or mutation request. */
enum class EditorOutcome {
    ACCEPTED,
    REJECTED,
    SURROUNDING_UNAVAILABLE,
    INVALIDATED,
}

/** Transient snapshot of surrounding text used for one operation and never retained. */
data class SurroundingSnapshot(
    val text: String,
    val selectionStart: Int,
    val selectionEnd: Int,
    val offset: Int,
)

/** Narrow connection abstraction isolating Android [InputConnection] IPC from session logic. */
interface EditorConnection {
    fun commitText(text: String, newCursorPosition: Int): Boolean
    fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean
    fun getSurroundingText(beforeLength: Int, afterLength: Int, flags: Int): SurroundingSnapshot?
    fun setSelection(start: Int, end: Int): Boolean
    fun performEditorAction(editorAction: Int): Boolean
    fun sendDeleteKeyPair(): Boolean
    fun sendEnterKeyPair(): Boolean
    fun sendDpadKeyPair(direction: Int): Boolean
}

/** Wraps the platform [InputConnection] without retaining snapshots or ever calling closeConnection(). */
class PlatformEditorConnection(
    private val ic: InputConnection,
) : EditorConnection {
    override fun commitText(text: String, newCursorPosition: Int): Boolean =
        ic.commitText(text, newCursorPosition)

    override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean =
        ic.deleteSurroundingTextInCodePoints(beforeLength, afterLength)

    override fun getSurroundingText(
        beforeLength: Int,
        afterLength: Int,
        flags: Int
    ): SurroundingSnapshot? {
        val surrounding = ic.getSurroundingText(beforeLength, afterLength, flags) ?: return null
        return SurroundingSnapshot(
            text = surrounding.text.toString(),
            selectionStart = surrounding.selectionStart,
            selectionEnd = surrounding.selectionEnd,
            offset = surrounding.offset,
        )
    }

    override fun setSelection(start: Int, end: Int): Boolean =
        ic.setSelection(start, end)

    override fun performEditorAction(editorAction: Int): Boolean =
        ic.performEditorAction(editorAction)

    override fun sendDeleteKeyPair(): Boolean = sendKeyPair(KeyEvent.KEYCODE_DEL)

    override fun sendEnterKeyPair(): Boolean = sendKeyPair(KeyEvent.KEYCODE_ENTER)

    override fun sendDpadKeyPair(direction: Int): Boolean =
        sendKeyPair(if (direction < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT)

    private fun sendKeyPair(keyCode: Int): Boolean {
        val eventTime = SystemClock.uptimeMillis()
        val down = KeyEvent(
            eventTime,
            eventTime,
            KeyEvent.ACTION_DOWN,
            keyCode,
            0,
            0,
            KeyCharacterMap.VIRTUAL_KEYBOARD,
            0,
            KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE,
        )
        val downOk = ic.sendKeyEvent(down)
        val up = KeyEvent(
            eventTime,
            eventTime,
            KeyEvent.ACTION_UP,
            keyCode,
            0,
            0,
            KeyCharacterMap.VIRTUAL_KEYBOARD,
            0,
            KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE,
        )
        val upOk = ic.sendKeyEvent(up)
        return downOk && upOk
    }
}

/** Grapheme boundary stepper used exclusively for spacebar cursor movement. */
interface GraphemeStepper {
    fun setLocale(locale: Locale)
    fun setText(text: String)
    fun preceding(offset: Int): Int
    fun following(offset: Int): Int
    fun clear()
}

/** Reusable platform ICU character [IcuBreakIterator] initialized lazily and cleared after each step. */
class IcuGraphemeStepper : GraphemeStepper {
    private var currentLocale: Locale = Locale.US
    private var iterator: IcuBreakIterator? = null

    override fun setLocale(locale: Locale) {
        if (locale != currentLocale) {
            currentLocale = locale
            iterator = null
        }
    }

    private fun requireIterator(): IcuBreakIterator =
        iterator ?: IcuBreakIterator.getCharacterInstance(currentLocale).also { iterator = it }

    override fun setText(text: String) {
        requireIterator().setText(text)
    }

    override fun preceding(offset: Int): Int = requireIterator().preceding(offset)

    override fun following(offset: Int): Int = requireIterator().following(offset)

    override fun clear() {
        iterator?.setText("")
    }
}

/**
 * Main-thread editor session around the current [InputConnection].
 * Enforces generation guards, zero persistent text caching, fresh selection reads before
 * selection-dependent operations, and explicit failure classification.
 */
class EditorSession(
    private val graphemeStepper: GraphemeStepper = IcuGraphemeStepper(),
) {
    private var lifecycle: SessionLifecycle = SessionLifecycle.CREATED

    var generation: Int = 0
        private set

    private var fieldSpec: EditorFieldSpec = EditorFieldSpec.DEFAULT

    var reportedSelectionStart: Int = UNKNOWN_OFFSET
        private set

    var reportedSelectionEnd: Int = UNKNOWN_OFFSET
        private set

    var reportedSelectionConfirmed: Boolean = false
        private set

    private var activeConnection: EditorConnection? = null
    private var dragActive: Boolean = false
    private var dragGeneration: Int = 0
    private var dragHasAnchor: Boolean = false
    private var dragAnchorAbs: Int = UNKNOWN_OFFSET
    private var dragExpectedCursor: Int = UNKNOWN_OFFSET

    private var deleteSwipeActive: Boolean = false
    private var deleteSwipeGeneration: Int = 0
    private var deleteSwipeFallbackMode: Boolean = false
    private var deleteSwipeAnchorEnd: Int = UNKNOWN_OFFSET
    private var deleteSwipeExpectedStart: Int = UNKNOWN_OFFSET

    fun onStartInput(spec: EditorFieldSpec, initialSelStart: Int, initialSelEnd: Int) {
        generation++
        activeConnection = null
        clearSpaceDrag()
        clearDeleteSwipe()
        graphemeStepper.clear()
        fieldSpec = spec
        if (initialSelStart >= 0 && initialSelEnd >= 0) {
            reportedSelectionStart = minOf(initialSelStart, initialSelEnd)
            reportedSelectionEnd = maxOf(initialSelStart, initialSelEnd)
            reportedSelectionConfirmed = true
        } else {
            reportedSelectionStart = UNKNOWN_OFFSET
            reportedSelectionEnd = UNKNOWN_OFFSET
            reportedSelectionConfirmed = false
        }
        lifecycle = SessionLifecycle.INPUT_STARTED
    }

    fun onStartInputView(
        connection: EditorConnection?,
        locale: Locale,
        spec: EditorFieldSpec = fieldSpec,
    ) {
        fieldSpec = spec
        activeConnection = connection
        clearSpaceDrag()
        clearDeleteSwipe()
        graphemeStepper.setLocale(locale)
        graphemeStepper.clear()
        lifecycle = SessionLifecycle.VIEW_SHOWN
    }

    fun onUpdateSelection(newSelStart: Int, newSelEnd: Int) {
        if (lifecycle == SessionLifecycle.INPUT_FINISHING || lifecycle == SessionLifecycle.DESTROYED) {
            return
        }
        if (newSelStart >= 0 && newSelEnd >= 0) {
            reportedSelectionStart = minOf(newSelStart, newSelEnd)
            reportedSelectionEnd = maxOf(newSelStart, newSelEnd)
            reportedSelectionConfirmed = true
        } else {
            reportedSelectionStart = UNKNOWN_OFFSET
            reportedSelectionEnd = UNKNOWN_OFFSET
            reportedSelectionConfirmed = false
        }
    }

    fun onFinishInputView() {
        clearSpaceDrag()
        clearDeleteSwipe()
        graphemeStepper.clear()
        if (lifecycle == SessionLifecycle.VIEW_SHOWN) {
            lifecycle = SessionLifecycle.INPUT_STARTED
        }
    }

    fun onFinishInput() {
        lifecycle = SessionLifecycle.INPUT_FINISHING
        generation++
        activeConnection = null
        fieldSpec = EditorFieldSpec.DEFAULT
        clearSpaceDrag()
        clearDeleteSwipe()
        graphemeStepper.clear()
        reportedSelectionStart = UNKNOWN_OFFSET
        reportedSelectionEnd = UNKNOWN_OFFSET
        reportedSelectionConfirmed = false
    }

    fun onDestroy() {
        lifecycle = SessionLifecycle.DESTROYED
        generation++
        activeConnection = null
        clearSpaceDrag()
        clearDeleteSwipe()
        graphemeStepper.clear()
    }

    fun endSpaceDrag() {
        clearSpaceDrag()
    }

    fun updateLocale(locale: Locale) {
        graphemeStepper.setLocale(locale)
        graphemeStepper.clear()
    }

    /** Commits [text] directly without batching or surrounding reads. */
    fun commitText(text: String, expectedGeneration: Int = generation): EditorOutcome {
        val conn = requireActiveConnection(expectedGeneration) ?: return EditorOutcome.INVALIDATED
        return executeMutation(conn) { it.commitText(text, 1) }
    }

    /**
     * Deletes the active selection or one code point before a collapsed cursor.
     * Sensitive, legacy, or unavailable-snapshot editors delegate one logical delete to the editor.
     */
    fun backspace(expectedGeneration: Int = generation): EditorOutcome {
        val conn = requireActiveConnection(expectedGeneration) ?: return EditorOutcome.INVALIDATED
        if (fieldSpec.isSensitive || fieldSpec.isLegacyTypeNull) {
            return executeMutation(conn) { it.sendDeleteKeyPair() }
        }

        val snapshot = try {
            conn.getSurroundingText(0, 0, 0)
        } catch (_: RuntimeException) {
            invalidateTransport()
            return EditorOutcome.INVALIDATED
        }

        if (snapshot == null || !hasValidSelectionIndices(snapshot)) {
            return executeMutation(conn) { it.sendDeleteKeyPair() }
        }

        return if (snapshot.selectionStart != snapshot.selectionEnd) {
            executeMutation(conn) { it.commitText("", 1) }
        } else {
            executeMutation(conn) { it.deleteSurroundingTextInCodePoints(1, 0) }
        }
    }

    /**
     * Steps the cursor by one grapheme cluster using a bounded transient snapshot and
     * absolute offset verification, clamping smoothly at document bounds and falling back
     * to DPAD key events on sensitive, legacy, or unavailable-surrounding editors.
     */
    fun stepSpaceCursor(direction: Int, expectedGeneration: Int = generation): EditorOutcome {
        if (direction != -1 && direction != 1) {
            return cancelDragWith(EditorOutcome.REJECTED)
        }
        val conn = requireActiveConnection(expectedGeneration) ?: return cancelDragWith(
            EditorOutcome.INVALIDATED
        )
        if (fieldSpec.isSensitive || fieldSpec.isLegacyTypeNull) {
            return executeMutation(conn) { it.sendDpadKeyPair(direction) }
        }

        val snapshot = try {
            conn.getSurroundingText(SPACE_CONTEXT_WINDOW, SPACE_CONTEXT_WINDOW, 0)
        } catch (_: RuntimeException) {
            invalidateTransport()
            return EditorOutcome.INVALIDATED
        }

        if (snapshot == null || snapshot.offset < 0 || !hasValidSelectionIndices(snapshot)) {
            if (!dragActive || dragGeneration != expectedGeneration) {
                return executeMutation(conn) { it.sendDpadKeyPair(direction) }
            }
            return cancelDragWith(EditorOutcome.SURROUNDING_UNAVAILABLE)
        }

        val localAnchor = minOf(snapshot.selectionStart, snapshot.selectionEnd)
        val localCursor = maxOf(snapshot.selectionStart, snapshot.selectionEnd)
        val absAnchorLong = snapshot.offset.toLong() + localAnchor.toLong()
        val absCursorLong = snapshot.offset.toLong() + localCursor.toLong()
        if (absAnchorLong < 0L || absCursorLong > Int.MAX_VALUE.toLong()) {
            return cancelDragWith(EditorOutcome.SURROUNDING_UNAVAILABLE)
        }
        val absAnchor = absAnchorLong.toInt()
        val absCursor = absCursorLong.toInt()

        if (!dragActive || dragGeneration != expectedGeneration) {
            dragActive = true
            dragGeneration = expectedGeneration
            dragHasAnchor = (absAnchor != absCursor)
            dragAnchorAbs = absAnchor
            dragExpectedCursor = absCursor
        } else if (absCursor != dragExpectedCursor || (dragHasAnchor && absAnchor != dragAnchorAbs)) {
            return cancelDragWith(EditorOutcome.REJECTED)
        }

        val targetLocal: Int
        try {
            graphemeStepper.setText(snapshot.text)
            if (direction < 0) {
                if (localCursor == 0) {
                    return if (snapshot.offset == 0) {
                        EditorOutcome.ACCEPTED
                    } else {
                        cancelDragWith(EditorOutcome.SURROUNDING_UNAVAILABLE)
                    }
                }
                val candidate = graphemeStepper.preceding(localCursor)
                if (candidate !in 0 until localCursor) {
                    return cancelDragWith(EditorOutcome.SURROUNDING_UNAVAILABLE)
                }
                if (snapshot.offset > 0 && candidate == 0) {
                    return cancelDragWith(EditorOutcome.SURROUNDING_UNAVAILABLE)
                }
                targetLocal = candidate
            } else {
                val charsAfter = snapshot.text.length - localCursor
                if (localCursor == snapshot.text.length) {
                    return EditorOutcome.ACCEPTED
                }
                val candidate = graphemeStepper.following(localCursor)
                if (candidate <= localCursor || candidate > snapshot.text.length) {
                    return cancelDragWith(EditorOutcome.SURROUNDING_UNAVAILABLE)
                }
                if (charsAfter >= SPACE_CONTEXT_WINDOW && candidate == snapshot.text.length) {
                    return cancelDragWith(EditorOutcome.SURROUNDING_UNAVAILABLE)
                }
                targetLocal = candidate
            }
        } finally {
            graphemeStepper.clear()
        }

        if (bisectsSurrogatePair(snapshot.text, targetLocal)) {
            return cancelDragWith(EditorOutcome.SURROUNDING_UNAVAILABLE)
        }

        val targetAbsLong = snapshot.offset.toLong() + targetLocal.toLong()
        if (targetAbsLong < 0L || targetAbsLong > Int.MAX_VALUE.toLong()) {
            return cancelDragWith(EditorOutcome.SURROUNDING_UNAVAILABLE)
        }
        val targetAbs = targetAbsLong.toInt()

        val nextStart: Int
        val nextEnd: Int
        val nextHasAnchor: Boolean
        if (dragHasAnchor && targetAbs > dragAnchorAbs) {
            nextStart = dragAnchorAbs
            nextEnd = targetAbs
            nextHasAnchor = true
        } else if (dragHasAnchor) {
            nextStart = dragAnchorAbs
            nextEnd = dragAnchorAbs
            nextHasAnchor = false
        } else {
            nextStart = targetAbs
            nextEnd = targetAbs
            nextHasAnchor = false
        }

        val outcome = executeMutation(conn) { it.setSelection(nextStart, nextEnd) }
        return when (outcome) {
            EditorOutcome.ACCEPTED -> {
                dragHasAnchor = nextHasAnchor
                dragExpectedCursor = nextEnd
                EditorOutcome.ACCEPTED
            }

            EditorOutcome.REJECTED,
            EditorOutcome.SURROUNDING_UNAVAILABLE,
            EditorOutcome.INVALIDATED,
                -> cancelDragWith(outcome)
        }
    }

    /**
     * Adjusts backward deletion highlight during a Delete swipe by one ICU grapheme cluster,
     * falling back to `KEYCODE_DEL` on sensitive, legacy, or unavailable-surrounding editors.
     */
    fun stepDeleteSwipe(direction: Int, expectedGeneration: Int = generation): EditorOutcome {
        if (direction != -1 && direction != 1) {
            return cancelDeleteSwipeWith(EditorOutcome.REJECTED)
        }
        val conn = requireActiveConnection(expectedGeneration)
            ?: return cancelDeleteSwipeWith(EditorOutcome.INVALIDATED)

        val useFallback = fieldSpec.isSensitive ||
                fieldSpec.isLegacyTypeNull ||
                (deleteSwipeActive && deleteSwipeGeneration == expectedGeneration && deleteSwipeFallbackMode)
        if (useFallback) {
            deleteSwipeActive = true
            deleteSwipeGeneration = expectedGeneration
            deleteSwipeFallbackMode = true
            return if (direction < 0) {
                val outcome = executeMutation(conn) { it.sendDeleteKeyPair() }
                if (outcome == EditorOutcome.REJECTED) cancelDeleteSwipeWith(outcome) else outcome
            } else {
                EditorOutcome.ACCEPTED
            }
        }

        val snapshot = try {
            conn.getSurroundingText(SPACE_CONTEXT_WINDOW, SPACE_CONTEXT_WINDOW, 0)
        } catch (_: RuntimeException) {
            invalidateTransport()
            return EditorOutcome.INVALIDATED
        }

        if (snapshot == null || snapshot.offset < 0 || !hasValidSelectionIndices(snapshot)) {
            if (!deleteSwipeActive || deleteSwipeGeneration != expectedGeneration) {
                deleteSwipeActive = true
                deleteSwipeGeneration = expectedGeneration
                deleteSwipeFallbackMode = true
                return if (direction < 0) {
                    val outcome = executeMutation(conn) { it.sendDeleteKeyPair() }
                    if (outcome == EditorOutcome.REJECTED) cancelDeleteSwipeWith(outcome) else outcome
                } else {
                    EditorOutcome.ACCEPTED
                }
            }
            return cancelDeleteSwipeWith(EditorOutcome.SURROUNDING_UNAVAILABLE)
        }

        val snapStart = minOf(snapshot.selectionStart, snapshot.selectionEnd)
        val snapEnd = maxOf(snapshot.selectionStart, snapshot.selectionEnd)
        val absStartLong = snapshot.offset.toLong() + snapStart.toLong()
        val absEndLong = snapshot.offset.toLong() + snapEnd.toLong()
        if (absStartLong < 0L || absEndLong > Int.MAX_VALUE.toLong()) {
            return cancelDeleteSwipeWith(EditorOutcome.SURROUNDING_UNAVAILABLE)
        }
        val absStart = absStartLong.toInt()
        val absEnd = absEndLong.toInt()

        if (!deleteSwipeActive || deleteSwipeGeneration != expectedGeneration) {
            deleteSwipeActive = true
            deleteSwipeGeneration = expectedGeneration
            deleteSwipeFallbackMode = false
            deleteSwipeAnchorEnd = absEnd
            deleteSwipeExpectedStart = absStart
        } else if (absStart != deleteSwipeExpectedStart || absEnd != deleteSwipeAnchorEnd) {
            return cancelDeleteSwipeWith(EditorOutcome.REJECTED)
        }

        val targetLocalStart: Int
        try {
            graphemeStepper.setText(snapshot.text)
            if (direction < 0) {
                if (snapStart == 0) {
                    return if (snapshot.offset == 0) {
                        EditorOutcome.ACCEPTED
                    } else {
                        cancelDeleteSwipeWith(EditorOutcome.SURROUNDING_UNAVAILABLE)
                    }
                }
                val candidate = graphemeStepper.preceding(snapStart)
                if (candidate !in 0 until snapStart) {
                    return cancelDeleteSwipeWith(EditorOutcome.SURROUNDING_UNAVAILABLE)
                }
                if (snapshot.offset > 0 && candidate == 0) {
                    return cancelDeleteSwipeWith(EditorOutcome.SURROUNDING_UNAVAILABLE)
                }
                targetLocalStart = candidate
            } else {
                if (absStart >= deleteSwipeAnchorEnd) {
                    return EditorOutcome.ACCEPTED
                }
                val localAnchorEnd =
                    (deleteSwipeAnchorEnd - snapshot.offset).coerceAtMost(snapshot.text.length)
                val charsAfterStart = snapshot.text.length - snapStart
                val candidate = graphemeStepper.following(snapStart)
                if (candidate <= snapStart || candidate > snapshot.text.length) {
                    return cancelDeleteSwipeWith(EditorOutcome.SURROUNDING_UNAVAILABLE)
                }
                if (charsAfterStart >= SPACE_CONTEXT_WINDOW && candidate == snapshot.text.length && localAnchorEnd > candidate) {
                    return cancelDeleteSwipeWith(EditorOutcome.SURROUNDING_UNAVAILABLE)
                }
                targetLocalStart = candidate.coerceAtMost(localAnchorEnd)
            }
        } finally {
            graphemeStepper.clear()
        }

        if (bisectsSurrogatePair(snapshot.text, targetLocalStart)) {
            return cancelDeleteSwipeWith(EditorOutcome.SURROUNDING_UNAVAILABLE)
        }

        val targetAbsLong = snapshot.offset.toLong() + targetLocalStart.toLong()
        if (targetAbsLong < 0L || targetAbsLong > deleteSwipeAnchorEnd.toLong()) {
            return cancelDeleteSwipeWith(EditorOutcome.SURROUNDING_UNAVAILABLE)
        }
        val targetAbsStart = targetAbsLong.toInt()

        val outcome =
            executeMutation(conn) { it.setSelection(targetAbsStart, deleteSwipeAnchorEnd) }
        return when (outcome) {
            EditorOutcome.ACCEPTED -> {
                deleteSwipeExpectedStart = targetAbsStart
                EditorOutcome.ACCEPTED
            }

            EditorOutcome.REJECTED,
            EditorOutcome.SURROUNDING_UNAVAILABLE,
            EditorOutcome.INVALIDATED,
                -> cancelDeleteSwipeWith(outcome)
        }
    }

    /** Completes an active Delete swipe, deleting the highlighted range if [commit] is true or restoring the cursor. */
    fun endDeleteSwipe(commit: Boolean, expectedGeneration: Int = generation): EditorOutcome {
        val wasActive = deleteSwipeActive && deleteSwipeGeneration == expectedGeneration
        val wasFallback = deleteSwipeFallbackMode
        val anchorEnd = deleteSwipeAnchorEnd
        val expectedStart = deleteSwipeExpectedStart
        clearDeleteSwipe()

        if (!wasActive || wasFallback || expectedStart >= anchorEnd) {
            return EditorOutcome.ACCEPTED
        }
        val conn = requireActiveConnection(expectedGeneration) ?: return EditorOutcome.INVALIDATED
        if (fieldSpec.isSensitive || fieldSpec.isLegacyTypeNull) {
            return EditorOutcome.ACCEPTED
        }

        if (!commit) {
            return executeMutation(conn) { it.setSelection(anchorEnd, anchorEnd) }
        }

        val snapshot = try {
            conn.getSurroundingText(0, 0, 0)
        } catch (_: RuntimeException) {
            invalidateTransport()
            return EditorOutcome.INVALIDATED
        }
        if (snapshot != null && hasValidSelectionIndices(snapshot) && snapshot.selectionStart != snapshot.selectionEnd) {
            return executeMutation(conn) { it.commitText("", 1) }
        }
        return EditorOutcome.ACCEPTED
    }

    /** Dispatches Enter deterministically according to the current [fieldSpec]. */
    fun performEnter(expectedGeneration: Int = generation): EditorOutcome {
        val conn = requireActiveConnection(expectedGeneration) ?: return EditorOutcome.INVALIDATED
        return executeMutation(conn) { c ->
            when (fieldSpec.enterAction) {
                EnterAction.NEWLINE -> c.commitText("\n", 1)
                EnterAction.CUSTOM_ACTION -> c.performEditorAction(fieldSpec.actionId)
                EnterAction.DONE -> c.performEditorAction(EditorInfo.IME_ACTION_DONE)
                EnterAction.GO -> c.performEditorAction(EditorInfo.IME_ACTION_GO)
                EnterAction.SEARCH -> c.performEditorAction(EditorInfo.IME_ACTION_SEARCH)
                EnterAction.SEND -> c.performEditorAction(EditorInfo.IME_ACTION_SEND)
                EnterAction.NEXT -> c.performEditorAction(EditorInfo.IME_ACTION_NEXT)
                EnterAction.PREVIOUS -> c.performEditorAction(EditorInfo.IME_ACTION_PREVIOUS)
                EnterAction.LEGACY_KEY_EVENT -> c.sendEnterKeyPair()
            }
        }
    }

    private inline fun executeMutation(
        conn: EditorConnection,
        block: (EditorConnection) -> Boolean,
    ): EditorOutcome {
        return try {
            val accepted = block(conn)
            reportedSelectionConfirmed = false
            if (accepted) EditorOutcome.ACCEPTED else EditorOutcome.REJECTED
        } catch (_: RuntimeException) {
            invalidateTransport()
            EditorOutcome.INVALIDATED
        }
    }

    private fun requireActiveConnection(expectedGeneration: Int): EditorConnection? {
        if (lifecycle != SessionLifecycle.VIEW_SHOWN || expectedGeneration != generation) {
            return null
        }
        return activeConnection
    }

    private fun invalidateTransport() {
        activeConnection = null
        reportedSelectionConfirmed = false
        clearSpaceDrag()
        clearDeleteSwipe()
        graphemeStepper.clear()
    }

    private fun clearSpaceDrag() {
        dragActive = false
        dragGeneration = 0
        dragHasAnchor = false
        dragAnchorAbs = UNKNOWN_OFFSET
        dragExpectedCursor = UNKNOWN_OFFSET
    }

    private fun cancelDragWith(outcome: EditorOutcome): EditorOutcome {
        clearSpaceDrag()
        return outcome
    }

    private fun clearDeleteSwipe() {
        deleteSwipeActive = false
        deleteSwipeGeneration = 0
        deleteSwipeFallbackMode = false
        deleteSwipeAnchorEnd = UNKNOWN_OFFSET
        deleteSwipeExpectedStart = UNKNOWN_OFFSET
    }

    private fun cancelDeleteSwipeWith(outcome: EditorOutcome): EditorOutcome {
        clearDeleteSwipe()
        return outcome
    }

    private fun hasValidSelectionIndices(snapshot: SurroundingSnapshot): Boolean =
        snapshot.selectionStart in 0..snapshot.text.length &&
                snapshot.selectionEnd in 0..snapshot.text.length

    private fun bisectsSurrogatePair(text: String, index: Int): Boolean =
        index in 1 until text.length &&
                Character.isHighSurrogate(text[index - 1]) &&
                Character.isLowSurrogate(text[index])

    companion object {
        const val UNKNOWN_OFFSET = -1
        const val SPACE_CONTEXT_WINDOW = 64
    }
}
