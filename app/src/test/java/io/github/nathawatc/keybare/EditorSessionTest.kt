package io.github.nathawatc.keybare

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import java.text.BreakIterator as JvmBreakIterator

class EditorSessionTest {
    @Test
    fun startInputPerformsNoSpeculativeSurroundingReadsAndGuardsGenerations() {
        val fake = FakeEditorConnection("hello", cursor = 5)
        val stepper = RecordingJvmStepper()
        val session = EditorSession(stepper)

        session.onStartInput(EditorFieldSpec.DEFAULT, -1, -1)
        assertEquals(EditorSession.UNKNOWN_OFFSET, session.reportedSelectionStart)
        assertEquals(EditorSession.UNKNOWN_OFFSET, session.reportedSelectionEnd)
        assertFalse(session.reportedSelectionConfirmed)
        assertEquals(0, fake.surroundingReadCount)

        session.onStartInputView(fake, Locale.US)
        assertEquals(0, fake.surroundingReadCount)

        val gen1 = session.generation
        assertEquals(EditorOutcome.ACCEPTED, session.commitText("!", gen1))
        assertFalse(session.reportedSelectionConfirmed)
        assertEquals("hello!", fake.document.toString())

        // Stale generation is invalidated and never touches connection.
        assertEquals(EditorOutcome.INVALIDATED, session.commitText("x", gen1 - 1))
        assertEquals("hello!", fake.document.toString())

        // Rejected mutation returns REJECTED and does not retry.
        fake.rejectNextMutation = true
        assertEquals(EditorOutcome.REJECTED, session.commitText("?", gen1))
        assertEquals("hello!", fake.document.toString())

        // After finish, operations are invalidated.
        session.onFinishInput()
        assertEquals(EditorOutcome.INVALIDATED, session.commitText("z", gen1))
        assertEquals(0, fake.closeConnectionCallCount)
    }

    @Test
    fun runtimeFailureInvalidatesConnectionWithoutCrash() {
        val fake = FakeEditorConnection("abc", cursor = 3)
        val session = EditorSession(RecordingJvmStepper())
        session.onStartInput(EditorFieldSpec.DEFAULT, 3, 3)
        session.onStartInputView(fake, Locale.US)
        val gen = session.generation

        fake.throwOnNextCall = true
        assertEquals(EditorOutcome.INVALIDATED, session.commitText("d", gen))
        assertEquals(EditorOutcome.INVALIDATED, session.commitText("d", gen))
    }

    @Test
    fun directBackspaceDeletesCodePointsAndSelectedRangesWithoutRelyingOnStaleCallback() {
        // Test Thai base + combining mark, supplementary emoji, and consecutive deletes before callback.
        val initial = "ก\u0E49\uD83D\uDE00a"
        val fake = FakeEditorConnection(initial, cursor = initial.length)
        val session = EditorSession(RecordingJvmStepper())
        session.onStartInput(EditorFieldSpec.DEFAULT, initial.length, initial.length)
        session.onStartInputView(fake, Locale.forLanguageTag("th-TH"))
        val gen = session.generation

        // Delete 'a', then 😀 (2 UTF-16 units via 1 code point), then combining mark \u0E49, leaving 'ก'.
        assertEquals(EditorOutcome.ACCEPTED, session.backspace(gen))
        assertEquals("ก\u0E49\uD83D\uDE00", fake.document.toString())

        assertEquals(EditorOutcome.ACCEPTED, session.backspace(gen))
        assertEquals("ก\u0E49", fake.document.toString())

        assertEquals(EditorOutcome.ACCEPTED, session.backspace(gen))
        assertEquals("ก", fake.document.toString())
        assertEquals(3, fake.deleteCodePointCalls)
        assertEquals(0, fake.deleteKeyPairCalls)

        // Even if an old onUpdateSelection callback reported a collapsed cursor, fresh snapshot
        // reveals a nonempty selection and deletes the range via commitText("", 1).
        session.onUpdateSelection(0, 0)
        fake.document.replace(0, fake.document.length, "hello world")
        fake.selStart = 6
        fake.selEnd = 11
        assertEquals(EditorOutcome.ACCEPTED, session.backspace(gen))
        assertEquals("hello ", fake.document.toString())
        assertEquals(listOf("" to 1), fake.commits)
    }

    @Test
    fun sensitiveLegacyAndNullSnapshotsUseSingleEditorDeletePairAndNeverRetry() {
        // Password field: zero surrounding reads, delegates delete key pair.
        val passwordSpec = EditorFieldSpec.fromRaw(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            EditorInfo.IME_ACTION_DONE,
            0,
            false,
            0,
        )
        val pwFake = FakeEditorConnection("secret", cursor = 6)
        val session = EditorSession(RecordingJvmStepper())
        session.onStartInput(passwordSpec, -1, -1)
        session.onStartInputView(pwFake, Locale.US)
        assertEquals(EditorOutcome.ACCEPTED, session.backspace(session.generation))
        assertEquals(0, pwFake.surroundingReadCount)
        assertEquals(1, pwFake.deleteKeyPairCalls)

        // TYPE_NULL editor: zero surrounding reads, delegates delete key pair.
        val nullSpec = EditorFieldSpec.fromRaw(InputType.TYPE_NULL, 0, 0, false, 0)
        val nullFake = FakeEditorConnection("text", cursor = 4)
        session.onStartInput(nullSpec, -1, -1)
        session.onStartInputView(nullFake, Locale.US)
        assertEquals(EditorOutcome.ACCEPTED, session.backspace(session.generation))
        assertEquals(0, nullFake.surroundingReadCount)
        assertEquals(1, nullFake.deleteKeyPairCalls)

        // Normal editor returning null surrounding text falls back to one delete key pair and stops on rejection.
        val unavailableFake = FakeEditorConnection("text", cursor = 4).apply {
            returnNullSurrounding = true
            rejectNextMutation = true
        }
        session.onStartInput(EditorFieldSpec.DEFAULT, 4, 4)
        session.onStartInputView(unavailableFake, Locale.US)
        assertEquals(EditorOutcome.REJECTED, session.backspace(session.generation))
        assertEquals(1, unavailableFake.surroundingReadCount)
        assertEquals(1, unavailableFake.deleteKeyPairCalls)
    }

    @Test
    fun spaceCursorDragHandlesGraphemesDelayedCallbacksAndEdgeGuards() {
        // String: "a" + "ก้" (2 UTF-16) + "😀" (2 UTF-16) -> total length 5.
        val text = "a\u0E01\u0E49\uD83D\uDE00"
        val fake = FakeEditorConnection(text, cursor = 5)
        val stepper = RecordingJvmStepper()
        val session = EditorSession(stepper)
        session.onStartInput(EditorFieldSpec.DEFAULT, 5, 5)
        session.onStartInputView(fake, Locale.forLanguageTag("th-TH"))
        val gen = session.generation

        // Step left across 😀 (5 -> 3), then across ก้ (3 -> 1), even with stale delayed callback!
        assertEquals(EditorOutcome.ACCEPTED, session.stepSpaceCursor(-1, gen))
        assertEquals(3, fake.selStart)
        session.onUpdateSelection(5, 5) // Delayed callback must NOT abort valid drag!

        assertEquals(EditorOutcome.ACCEPTED, session.stepSpaceCursor(-1, gen))
        assertEquals(1, fake.selStart)

        // Step right across ก้ (1 -> 3).
        assertEquals(EditorOutcome.ACCEPTED, session.stepSpaceCursor(1, gen))
        assertEquals(3, fake.selStart)
        assertTrue(stepper.clearedAfterEveryUse)

        // External cursor move (mismatch with expected target 3) aborts drag safely.
        fake.selStart = 2
        fake.selEnd = 2
        assertEquals(EditorOutcome.REJECTED, session.stepSpaceCursor(-1, gen))

        // Unknown offset (< 0) when starting a drag falls back cleanly to DPAD without throwing.
        fake.forcedOffset = -1
        fake.selStart = 2
        fake.selEnd = 2
        assertEquals(EditorOutcome.ACCEPTED, session.stepSpaceCursor(-1, gen))
        assertEquals(listOf(-1), fake.dpadKeyPairs)
        session.endSpaceDrag()

        // Active selection adjusts end across grapheme clusters without dropping selection until collapsed.
        fake.forcedOffset = null
        fake.dpadKeyPairs.clear()
        fake.selStart = 1
        fake.selEnd = 5
        assertEquals(EditorOutcome.ACCEPTED, session.stepSpaceCursor(-1, gen))
        assertEquals(1, fake.selStart)
        assertEquals(3, fake.selEnd)
        assertEquals(EditorOutcome.ACCEPTED, session.stepSpaceCursor(-1, gen))
        assertEquals(1, fake.selStart)
        assertEquals(1, fake.selEnd)
        session.endSpaceDrag()

        // Boundary clamping at document start keeps drag alive so reversing moves forward smoothly.
        fake.selStart = 0
        fake.selEnd = 0
        assertEquals(EditorOutcome.ACCEPTED, session.stepSpaceCursor(-1, gen))
        assertEquals(0, fake.selStart)
        assertEquals(EditorOutcome.ACCEPTED, session.stepSpaceCursor(1, gen))
        assertEquals(1, fake.selStart)
        session.endSpaceDrag()

        // Mid-drag truncated left edge (offset > 0, window hits boundary 0) returns SURROUNDING_UNAVAILABLE.
        val longText = "x".repeat(100) + "y"
        val edgeFake = FakeEditorConnection(longText, cursor = 1)
        edgeFake.forcedSnapshot = SurroundingSnapshot(
            text = "ab",
            selectionStart = 1,
            selectionEnd = 1,
            offset = 50,
        )
        session.onStartInput(EditorFieldSpec.DEFAULT, 51, 51)
        session.onStartInputView(edgeFake, Locale.US)
        assertEquals(
            EditorOutcome.SURROUNDING_UNAVAILABLE,
            session.stepSpaceCursor(-1, session.generation)
        )
        assertTrue(stepper.clearedCount > 0)

        // Sensitive editor delegates space swipe via DPAD without reading text.
        val pwSpec = EditorFieldSpec.fromRaw(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            EditorInfo.IME_ACTION_DONE,
            0,
            false,
            0,
        )
        val pwFake = FakeEditorConnection("secret", cursor = 6)
        session.onStartInput(pwSpec, -1, -1)
        session.onStartInputView(pwFake, Locale.US)
        assertEquals(EditorOutcome.ACCEPTED, session.stepSpaceCursor(-1, session.generation))
        assertEquals(EditorOutcome.ACCEPTED, session.stepSpaceCursor(1, session.generation))
        assertEquals(0, pwFake.surroundingReadCount)
        assertEquals(listOf(-1, 1), pwFake.dpadKeyPairs)
    }

    @Test
    fun deleteSwipeSelectsGraphemesDeletesOnReleaseAndRestoresOnCancel() {
        val text = "a\u0E01\u0E49\uD83D\uDE00"
        val fake = FakeEditorConnection(text, cursor = 5)
        val session = EditorSession(RecordingJvmStepper())
        session.onStartInput(EditorFieldSpec.DEFAULT, 5, 5)
        session.onStartInputView(fake, Locale.forLanguageTag("th-TH"))
        val gen = session.generation

        // Swipe left across 😀 (5 -> 3), then ก้ (3 -> 1), then shrink back right (1 -> 3).
        assertEquals(EditorOutcome.ACCEPTED, session.stepDeleteSwipe(-1, gen))
        assertEquals(3, fake.selStart)
        assertEquals(5, fake.selEnd)
        assertEquals(EditorOutcome.ACCEPTED, session.stepDeleteSwipe(-1, gen))
        assertEquals(1, fake.selStart)
        assertEquals(5, fake.selEnd)
        assertEquals(EditorOutcome.ACCEPTED, session.stepDeleteSwipe(1, gen))
        assertEquals(3, fake.selStart)
        assertEquals(5, fake.selEnd)

        // Release commits deletion of highlighted range (😀), leaving "aก้".
        assertEquals(EditorOutcome.ACCEPTED, session.endDeleteSwipe(commit = true, gen))
        assertEquals("a\u0E01\u0E49", fake.document.toString())
        assertEquals(3, fake.selStart)
        assertEquals(3, fake.selEnd)

        // Swipe left to start + clamp at 0, then cancel restores cursor without deleting.
        assertEquals(EditorOutcome.ACCEPTED, session.stepDeleteSwipe(-1, gen))
        assertEquals(EditorOutcome.ACCEPTED, session.stepDeleteSwipe(-1, gen))
        assertEquals(EditorOutcome.ACCEPTED, session.stepDeleteSwipe(-1, gen)) // clamps at 0
        assertEquals(0, fake.selStart)
        assertEquals(3, fake.selEnd)
        assertEquals(EditorOutcome.ACCEPTED, session.endDeleteSwipe(commit = false, gen))
        assertEquals("a\u0E01\u0E49", fake.document.toString())
        assertEquals(3, fake.selStart)
        assertEquals(3, fake.selEnd)

        // Password editor delegates KEYCODE_DEL with zero surrounding reads.
        val pwSpec = EditorFieldSpec.fromRaw(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            EditorInfo.IME_ACTION_DONE,
            0,
            false,
            0,
        )
        val pwFake = FakeEditorConnection("secret", cursor = 6)
        session.onStartInput(pwSpec, -1, -1)
        session.onStartInputView(pwFake, Locale.US)
        assertEquals(EditorOutcome.ACCEPTED, session.stepDeleteSwipe(-1, session.generation))
        assertEquals(EditorOutcome.ACCEPTED, session.stepDeleteSwipe(1, session.generation))
        assertEquals(
            EditorOutcome.ACCEPTED,
            session.endDeleteSwipe(commit = false, session.generation)
        )
        assertEquals(0, pwFake.surroundingReadCount)
        assertEquals(1, pwFake.deleteKeyPairCalls)
        assertEquals("secre", pwFake.document.toString())
    }

    @Test
    fun enterDispatchesDeterministicActionAndNeverRetriesRejectedActionAsNewline() {
        val fake = FakeEditorConnection("", cursor = 0)
        val session = EditorSession(RecordingJvmStepper())

        // Custom action with actionId.
        val customSpec = EditorFieldSpec.fromRaw(
            InputType.TYPE_CLASS_TEXT,
            EditorInfo.IME_ACTION_DONE,
            actionId = 77,
            hasActionLabel = true,
            initialCapsMode = 0,
        )
        session.onStartInput(customSpec, 0, 0)
        session.onStartInputView(fake, Locale.US)
        val gen1 = session.generation
        assertEquals(EditorOutcome.ACCEPTED, session.performEnter(gen1))
        assertEquals(listOf(77), fake.editorActions)

        // Rejected action NEVER falls back to newline commit.
        fake.rejectNextMutation = true
        assertEquals(EditorOutcome.REJECTED, session.performEnter(gen1))
        assertTrue(fake.commits.isEmpty())

        // Stale generation never executes previous editor's action.
        session.onStartInput(EditorFieldSpec.DEFAULT, 0, 0)
        session.onStartInputView(fake, Locale.US)
        assertEquals(EditorOutcome.INVALIDATED, session.performEnter(gen1))
        assertEquals(EditorOutcome.ACCEPTED, session.performEnter(session.generation))
        assertEquals(listOf("\n" to 1), fake.commits)

        // TYPE_NULL uses enter key event pair.
        val nullSpec = EditorFieldSpec.fromRaw(InputType.TYPE_NULL, 0, 0, false, 0)
        session.onStartInput(nullSpec, -1, -1)
        session.onStartInputView(fake, Locale.US)
        assertEquals(EditorOutcome.ACCEPTED, session.performEnter(session.generation))
        assertEquals(1, fake.enterKeyPairCalls)
    }

    private class RecordingJvmStepper : GraphemeStepper {
        private var iterator = JvmBreakIterator.getCharacterInstance(Locale.US)
        var clearedCount = 0
        private var hasActiveText = false
        private var overwrittenWithoutClear = false

        val clearedAfterEveryUse: Boolean
            get() = !hasActiveText && !overwrittenWithoutClear

        override fun setLocale(locale: Locale) {
            iterator = JvmBreakIterator.getCharacterInstance(locale)
        }

        override fun setText(text: String) {
            if (hasActiveText) {
                overwrittenWithoutClear = true
            }
            hasActiveText = true
            iterator.setText(text)
        }

        override fun preceding(offset: Int): Int = iterator.preceding(offset)

        override fun following(offset: Int): Int = iterator.following(offset)

        override fun clear() {
            iterator.setText("")
            if (hasActiveText) {
                clearedCount++
                hasActiveText = false
            }
        }
    }

    private class FakeEditorConnection(initialText: String, cursor: Int) : EditorConnection {
        val document = StringBuilder(initialText)
        var selStart = cursor
        var selEnd = cursor
        var rejectNextMutation = false
        var throwOnNextCall = false
        var returnNullSurrounding = false
        var forcedOffset: Int? = null
        var forcedSnapshot: SurroundingSnapshot? = null

        var surroundingReadCount = 0
        var deleteCodePointCalls = 0
        var deleteKeyPairCalls = 0
        var enterKeyPairCalls = 0
        var closeConnectionCallCount = 0
        val dpadKeyPairs = ArrayList<Int>()
        val commits = ArrayList<Pair<String, Int>>()
        val editorActions = ArrayList<Int>()

        override fun commitText(text: String, newCursorPosition: Int): Boolean {
            checkThrow()
            if (rejectNextMutation) {
                rejectNextMutation = false
                return false
            }
            commits.add(text to newCursorPosition)
            val s = minOf(selStart, selEnd)
            val e = maxOf(selStart, selEnd)
            document.replace(s, e, text)
            val next = s + text.length
            selStart = next
            selEnd = next
            return true
        }

        override fun deleteSurroundingTextInCodePoints(
            beforeLength: Int,
            afterLength: Int
        ): Boolean {
            checkThrow()
            deleteCodePointCalls++
            if (rejectNextMutation) {
                rejectNextMutation = false
                return false
            }
            val s = minOf(selStart, selEnd)
            var delStart = s
            var remaining = beforeLength
            while (remaining > 0 && delStart > 0) {
                val cp = Character.codePointBefore(document, delStart)
                delStart -= Character.charCount(cp)
                remaining--
            }
            document.delete(delStart, s)
            val lenDelta = s - delStart
            selStart = delStart
            selEnd = (maxOf(selStart, selEnd) - lenDelta).coerceAtLeast(delStart)
            return true
        }

        override fun getSurroundingText(
            beforeLength: Int,
            afterLength: Int,
            flags: Int
        ): SurroundingSnapshot? {
            checkThrow()
            surroundingReadCount++
            if (returnNullSurrounding) return null
            forcedSnapshot?.let { return it }
            val start = (minOf(selStart, selEnd) - beforeLength).coerceAtLeast(0)
            val end = (maxOf(selStart, selEnd) + afterLength).coerceAtMost(document.length)
            return SurroundingSnapshot(
                text = document.substring(start, end),
                selectionStart = selStart - start,
                selectionEnd = selEnd - start,
                offset = forcedOffset ?: start,
            )
        }

        override fun setSelection(start: Int, end: Int): Boolean {
            checkThrow()
            if (rejectNextMutation) {
                rejectNextMutation = false
                return false
            }
            selStart = start.coerceIn(0, document.length)
            selEnd = end.coerceIn(0, document.length)
            return true
        }

        override fun performEditorAction(editorAction: Int): Boolean {
            checkThrow()
            if (rejectNextMutation) {
                rejectNextMutation = false
                return false
            }
            editorActions.add(editorAction)
            return true
        }

        override fun sendDeleteKeyPair(): Boolean {
            checkThrow()
            deleteKeyPairCalls++
            if (rejectNextMutation) {
                rejectNextMutation = false
                return false
            }
            if (selStart != selEnd) {
                val s = minOf(selStart, selEnd)
                val e = maxOf(selStart, selEnd)
                document.delete(s, e)
                selStart = s
                selEnd = s
            } else if (selStart > 0) {
                val cp = Character.codePointBefore(document, selStart)
                val delStart = selStart - Character.charCount(cp)
                document.delete(delStart, selStart)
                selStart = delStart
                selEnd = delStart
            }
            return true
        }

        override fun sendEnterKeyPair(): Boolean {
            checkThrow()
            enterKeyPairCalls++
            if (rejectNextMutation) {
                rejectNextMutation = false
                return false
            }
            return true
        }

        override fun sendDpadKeyPair(direction: Int): Boolean {
            checkThrow()
            dpadKeyPairs.add(direction)
            if (rejectNextMutation) {
                rejectNextMutation = false
                return false
            }
            val next = (selEnd + if (direction < 0) -1 else 1).coerceIn(0, document.length)
            selStart = next
            selEnd = next
            return true
        }

        private fun checkThrow() {
            if (throwOnNextCall) {
                throwOnNextCall = false
                throw IllegalStateException("Simulated dead binder")
            }
        }
    }
}
