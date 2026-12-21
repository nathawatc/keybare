package io.github.nathawatc.keybare

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.MatcherAssert.assertThat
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

        session.onStartInput(EditorFieldSpec.DEFAULT)
        assertThat(fake.surroundingReadCount, equalTo(0))

        session.onStartInputView(fake, Locale.US)
        assertThat(fake.surroundingReadCount, equalTo(0))

        val gen1 = session.generation
        assertThat(session.commitText("!", gen1), equalTo(EditorOutcome.ACCEPTED))
        assertThat(fake.document.toString(), equalTo("hello!"))

        // Stale generation is invalidated and never touches connection.
        assertThat(session.commitText("x", gen1 - 1), equalTo(EditorOutcome.INVALIDATED))
        assertThat(fake.document.toString(), equalTo("hello!"))

        // Rejected mutation returns REJECTED and does not retry.
        fake.rejectNextMutation = true
        assertThat(session.commitText("?", gen1), equalTo(EditorOutcome.REJECTED))
        assertThat(fake.document.toString(), equalTo("hello!"))

        // After finish, operations are invalidated.
        session.onFinishInput()
        assertThat(session.commitText("z", gen1), equalTo(EditorOutcome.INVALIDATED))
        assertThat(fake.closeConnectionCallCount, equalTo(0))
    }

    @Test
    fun runtimeFailureInvalidatesConnectionWithoutCrash() {
        val fake = FakeEditorConnection("abc", cursor = 3)
        val session = EditorSession(RecordingJvmStepper())
        session.onStartInput(EditorFieldSpec.DEFAULT)
        session.onStartInputView(fake, Locale.US)
        val gen = session.generation

        fake.throwOnNextCall = true
        assertThat(session.commitText("d", gen), equalTo(EditorOutcome.INVALIDATED))
        assertThat(session.commitText("d", gen), equalTo(EditorOutcome.INVALIDATED))
    }

    @Test
    fun directBackspaceDeletesCodePointsAndSelectedRangesWithoutRelyingOnStaleCallback() {
        // Test Thai base + combining mark, supplementary emoji, and consecutive deletes before callback.
        val initial = "ก\u0E49\uD83D\uDE00a"
        val fake = FakeEditorConnection(initial, cursor = initial.length)
        val session = EditorSession(RecordingJvmStepper())
        session.onStartInput(EditorFieldSpec.DEFAULT)
        session.onStartInputView(fake, Locale.forLanguageTag("th-TH"))
        val gen = session.generation

        // Delete 'a', then 😀 (2 UTF-16 units via 1 code point), then combining mark \u0E49, leaving 'ก'.
        assertThat(session.backspace(gen), equalTo(EditorOutcome.ACCEPTED))
        assertThat(fake.document.toString(), equalTo("ก\u0E49\uD83D\uDE00"))

        assertThat(session.backspace(gen), equalTo(EditorOutcome.ACCEPTED))
        assertThat(fake.document.toString(), equalTo("ก\u0E49"))

        assertThat(session.backspace(gen), equalTo(EditorOutcome.ACCEPTED))
        assertThat(fake.document.toString(), equalTo("ก"))
        assertThat(fake.deleteCodePointCalls, equalTo(3))
        assertThat(fake.deleteKeyPairCalls, equalTo(0))

        // Fresh snapshot reveals a nonempty selection and deletes the range via commitText("", 1).
        fake.document.replace(0, fake.document.length, "hello world")
        fake.selStart = 6
        fake.selEnd = 11
        assertThat(session.backspace(gen), equalTo(EditorOutcome.ACCEPTED))
        assertThat(fake.document.toString(), equalTo("hello "))
        assertThat(fake.commits, equalTo(listOf("" to 1)))
    }

    @Test
    fun sensitiveLegacyAndNullSnapshotsUseSingleEditorDeletePairAndNeverRetry() {
        // Password field: zero surrounding reads, delegates delete key pair.
        val passwordSpec = EditorFieldSpec.fromRaw(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            EditorInfo.IME_ACTION_DONE,
            0,
            false,
        )
        val pwFake = FakeEditorConnection("secret", cursor = 6)
        val session = EditorSession(RecordingJvmStepper())
        session.onStartInput(passwordSpec)
        session.onStartInputView(pwFake, Locale.US)
        assertThat(session.backspace(session.generation), equalTo(EditorOutcome.ACCEPTED))
        assertThat(pwFake.surroundingReadCount, equalTo(0))
        assertThat(pwFake.deleteKeyPairCalls, equalTo(1))

        // TYPE_NULL editor: zero surrounding reads, delegates delete key pair.
        val nullSpec = EditorFieldSpec.fromRaw(InputType.TYPE_NULL, 0, 0, false)
        val nullFake = FakeEditorConnection("text", cursor = 4)
        session.onStartInput(nullSpec)
        session.onStartInputView(nullFake, Locale.US)
        assertThat(session.backspace(session.generation), equalTo(EditorOutcome.ACCEPTED))
        assertThat(nullFake.surroundingReadCount, equalTo(0))
        assertThat(nullFake.deleteKeyPairCalls, equalTo(1))

        // Normal editor returning null surrounding text falls back to one delete key pair and stops on rejection.
        val unavailableFake = FakeEditorConnection("text", cursor = 4).apply {
            returnNullSurrounding = true
            rejectNextMutation = true
        }
        session.onStartInput(EditorFieldSpec.DEFAULT)
        session.onStartInputView(unavailableFake, Locale.US)
        assertThat(session.backspace(session.generation), equalTo(EditorOutcome.REJECTED))
        assertThat(unavailableFake.surroundingReadCount, equalTo(1))
        assertThat(unavailableFake.deleteKeyPairCalls, equalTo(1))
    }

    @Test
    fun spaceCursorDragHandlesGraphemesDelayedCallbacksAndEdgeGuards() {
        // String: "a" + "ก้" (2 UTF-16) + "😀" (2 UTF-16) -> total length 5.
        val text = "a\u0E01\u0E49\uD83D\uDE00"
        val fake = FakeEditorConnection(text, cursor = 5)
        val stepper = RecordingJvmStepper()
        val session = EditorSession(stepper)
        session.onStartInput(EditorFieldSpec.DEFAULT)
        session.onStartInputView(fake, Locale.forLanguageTag("th-TH"))
        val gen = session.generation

        // Step left across 😀 (5 -> 3), then across ก้ (3 -> 1).
        assertThat(session.stepSpaceCursor(-1, gen), equalTo(EditorOutcome.ACCEPTED))
        assertThat(fake.selStart, equalTo(3))

        assertThat(session.stepSpaceCursor(-1, gen), equalTo(EditorOutcome.ACCEPTED))
        assertThat(fake.selStart, equalTo(1))

        // Step right across ก้ (1 -> 3).
        assertThat(session.stepSpaceCursor(1, gen), equalTo(EditorOutcome.ACCEPTED))
        assertThat(fake.selStart, equalTo(3))
        assertThat(stepper.clearedAfterEveryUse, equalTo(true))

        // External cursor move (mismatch with expected target 3) aborts drag safely.
        fake.selStart = 2
        fake.selEnd = 2
        assertThat(session.stepSpaceCursor(-1, gen), equalTo(EditorOutcome.REJECTED))

        // Unknown offset (< 0) when starting a drag falls back cleanly to DPAD without throwing.
        fake.forcedOffset = -1
        fake.selStart = 2
        fake.selEnd = 2
        assertThat(session.stepSpaceCursor(-1, gen), equalTo(EditorOutcome.ACCEPTED))
        assertThat(fake.dpadKeyPairs, equalTo(listOf(-1)))
        session.endSpaceDrag()

        // Active selection adjusts end across grapheme clusters without dropping selection until collapsed.
        fake.forcedOffset = null
        fake.dpadKeyPairs.clear()
        fake.selStart = 1
        fake.selEnd = 5
        assertThat(session.stepSpaceCursor(-1, gen), equalTo(EditorOutcome.ACCEPTED))
        assertThat(fake.selStart, equalTo(1))
        assertThat(fake.selEnd, equalTo(3))
        assertThat(session.stepSpaceCursor(-1, gen), equalTo(EditorOutcome.ACCEPTED))
        assertThat(fake.selStart, equalTo(1))
        assertThat(fake.selEnd, equalTo(1))
        session.endSpaceDrag()

        // Boundary clamping at document start keeps drag alive so reversing moves forward smoothly.
        fake.selStart = 0
        fake.selEnd = 0
        assertThat(session.stepSpaceCursor(-1, gen), equalTo(EditorOutcome.ACCEPTED))
        assertThat(fake.selStart, equalTo(0))
        assertThat(session.stepSpaceCursor(1, gen), equalTo(EditorOutcome.ACCEPTED))
        assertThat(fake.selStart, equalTo(1))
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
        session.onStartInput(EditorFieldSpec.DEFAULT)
        session.onStartInputView(edgeFake, Locale.US)
        assertThat(
            session.stepSpaceCursor(-1, session.generation),
            equalTo(EditorOutcome.SURROUNDING_UNAVAILABLE),
        )
        assertTrue(stepper.clearedCount > 0)

        // Sensitive editor delegates space swipe via DPAD without reading text.
        val pwSpec = EditorFieldSpec.fromRaw(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            EditorInfo.IME_ACTION_DONE,
            0,
            false,
        )
        val pwFake = FakeEditorConnection("secret", cursor = 6)
        session.onStartInput(pwSpec)
        session.onStartInputView(pwFake, Locale.US)
        assertThat(session.stepSpaceCursor(-1, session.generation), equalTo(EditorOutcome.ACCEPTED))
        assertThat(session.stepSpaceCursor(1, session.generation), equalTo(EditorOutcome.ACCEPTED))
        assertThat(pwFake.surroundingReadCount, equalTo(0))
        assertThat(pwFake.dpadKeyPairs, equalTo(listOf(-1, 1)))
    }

    @Test
    fun deleteSwipeSelectsGraphemesDeletesOnReleaseAndRestoresOnCancel() {
        val text = "a\u0E01\u0E49\uD83D\uDE00"
        val fake = FakeEditorConnection(text, cursor = 5)
        val session = EditorSession(RecordingJvmStepper())
        session.onStartInput(EditorFieldSpec.DEFAULT)
        session.onStartInputView(fake, Locale.forLanguageTag("th-TH"))
        val gen = session.generation

        // Swipe left across 😀 (5 -> 3), then ก้ (3 -> 1), then shrink back right (1 -> 3).
        assertThat(session.stepDeleteSwipe(-1, gen), equalTo(EditorOutcome.ACCEPTED))
        assertThat(fake.selStart, equalTo(3))
        assertThat(fake.selEnd, equalTo(5))
        assertThat(session.stepDeleteSwipe(-1, gen), equalTo(EditorOutcome.ACCEPTED))
        assertThat(fake.selStart, equalTo(1))
        assertThat(fake.selEnd, equalTo(5))
        assertThat(session.stepDeleteSwipe(1, gen), equalTo(EditorOutcome.ACCEPTED))
        assertThat(fake.selStart, equalTo(3))
        assertThat(fake.selEnd, equalTo(5))

        // Release commits deletion of highlighted range (😀), leaving "aก้".
        assertThat(session.endDeleteSwipe(commit = true, gen), equalTo(EditorOutcome.ACCEPTED))
        assertThat(fake.document.toString(), equalTo("a\u0E01\u0E49"))
        assertThat(fake.selStart, equalTo(3))
        assertThat(fake.selEnd, equalTo(3))

        // Swipe left to start + clamp at 0, then cancel restores cursor without deleting.
        assertThat(session.stepDeleteSwipe(-1, gen), equalTo(EditorOutcome.ACCEPTED))
        assertThat(session.stepDeleteSwipe(-1, gen), equalTo(EditorOutcome.ACCEPTED))
        assertThat(session.stepDeleteSwipe(-1, gen), equalTo(EditorOutcome.ACCEPTED)) // clamps at 0
        assertThat(fake.selStart, equalTo(0))
        assertThat(fake.selEnd, equalTo(3))
        assertThat(session.endDeleteSwipe(commit = false, gen), equalTo(EditorOutcome.ACCEPTED))
        assertThat(fake.document.toString(), equalTo("a\u0E01\u0E49"))
        assertThat(fake.selStart, equalTo(3))
        assertThat(fake.selEnd, equalTo(3))

        // Password editor delegates KEYCODE_DEL with zero surrounding reads.
        val pwSpec = EditorFieldSpec.fromRaw(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            EditorInfo.IME_ACTION_DONE,
            0,
            false,
        )
        val pwFake = FakeEditorConnection("secret", cursor = 6)
        session.onStartInput(pwSpec)
        session.onStartInputView(pwFake, Locale.US)
        assertThat(session.stepDeleteSwipe(-1, session.generation), equalTo(EditorOutcome.ACCEPTED))
        assertThat(session.stepDeleteSwipe(1, session.generation), equalTo(EditorOutcome.ACCEPTED))
        assertThat(
            session.endDeleteSwipe(commit = false, session.generation),
            equalTo(EditorOutcome.ACCEPTED),
        )
        assertThat(pwFake.surroundingReadCount, equalTo(0))
        assertThat(pwFake.deleteKeyPairCalls, equalTo(1))
        assertThat(pwFake.document.toString(), equalTo("secre"))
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
        )
        session.onStartInput(customSpec)
        session.onStartInputView(fake, Locale.US)
        val gen1 = session.generation
        assertThat(session.performEnter(gen1), equalTo(EditorOutcome.ACCEPTED))
        assertThat(fake.editorActions, equalTo(listOf(77)))

        // Rejected action NEVER falls back to newline commit.
        fake.rejectNextMutation = true
        assertThat(session.performEnter(gen1), equalTo(EditorOutcome.REJECTED))
        assertThat(fake.commits.isEmpty(), equalTo(true))

        // Stale generation never executes previous editor's action.
        session.onStartInput(EditorFieldSpec.DEFAULT)
        session.onStartInputView(fake, Locale.US)
        assertThat(session.performEnter(gen1), equalTo(EditorOutcome.INVALIDATED))
        assertThat(session.performEnter(session.generation), equalTo(EditorOutcome.ACCEPTED))
        assertThat(fake.commits, equalTo(listOf("\n" to 1)))

        // TYPE_NULL uses enter key event pair.
        val nullSpec = EditorFieldSpec.fromRaw(InputType.TYPE_NULL, 0, 0, false)
        session.onStartInput(nullSpec)
        session.onStartInputView(fake, Locale.US)
        assertThat(session.performEnter(session.generation), equalTo(EditorOutcome.ACCEPTED))
        assertThat(fake.enterKeyPairCalls, equalTo(1))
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

    @Test
    fun performPasteInvokesSystemPasteContextMenuActionWithSessionGuards() {
        val fake = FakeEditorConnection("hello", cursor = 5)
        val session = EditorSession(RecordingJvmStepper())

        session.onStartInput(EditorFieldSpec.DEFAULT)
        session.onStartInputView(fake, Locale.US)
        val gen = session.generation

        assertThat(session.performPaste(gen), equalTo(EditorOutcome.ACCEPTED))
        assertThat(fake.contextMenuActions, equalTo(listOf(android.R.id.paste)))
        assertThat(fake.surroundingReadCount, equalTo(0))

        // Stale generation is invalidated without touching connection.
        assertThat(session.performPaste(gen - 1), equalTo(EditorOutcome.INVALIDATED))
        assertThat(fake.contextMenuActions.size, equalTo(1))

        // Rejected mutation returns REJECTED.
        fake.rejectNextMutation = true
        assertThat(session.performPaste(gen), equalTo(EditorOutcome.REJECTED))
        assertThat(fake.contextMenuActions.size, equalTo(1))

        // Runtime exception invalidates transport cleanly.
        fake.throwOnNextCall = true
        assertThat(session.performPaste(gen), equalTo(EditorOutcome.INVALIDATED))
        assertThat(session.performPaste(gen), equalTo(EditorOutcome.INVALIDATED))

        // After finish, operations are invalidated.
        session.onFinishInput()
        assertThat(session.performPaste(gen), equalTo(EditorOutcome.INVALIDATED))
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
        val contextMenuActions = ArrayList<Int>()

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

        override fun performContextMenuAction(id: Int): Boolean {
            checkThrow()
            if (rejectNextMutation) {
                rejectNextMutation = false
                return false
            }
            contextMenuActions.add(id)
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
