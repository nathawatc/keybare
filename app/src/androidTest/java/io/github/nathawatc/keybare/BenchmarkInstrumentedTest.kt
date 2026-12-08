package io.github.nathawatc.keybare

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import android.view.View.MeasureSpec
import android.view.inputmethod.EditorInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.MatcherAssert.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class BenchmarkInstrumentedTest {
    @Test
    fun measureDrawCostInputLatencyAndIpcCounts() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val host = ImeTestHostFixture(activity)
                val state = KeyboardState().apply {
                    onStartInput(EditorFieldSpec.DEFAULT, SubtypeId.EN_US)
                }
                val ref = ReferenceMetrics(1080, 2400, isLandscape = false)
                val config = Config()
                val view = KeyboardView(activity)

                var commitCount = 0
                val countingConnection = CountingConnection()
                val session = EditorSession()
                session.onStartInput(EditorFieldSpec.DEFAULT, 10, 10)
                session.onStartInputView(countingConnection, Locale.US, EditorFieldSpec.DEFAULT)

                view.actionListener = object : KeyboardActionListener {
                    override fun onCommitText(text: String, keyKind: Byte) {
                        session.commitText(text, session.generation)
                        commitCount++
                    }

                    override fun onDelete(): Boolean =
                        session.backspace(session.generation) == EditorOutcome.ACCEPTED

                    override fun onEnter() {
                        session.performEnter(session.generation)
                    }

                    override fun onShiftTap() = Unit
                    override fun onToggleSymbols() = Unit
                    override fun onToggleLanguage() = Unit
                    override fun onTogglePhoneSymbols() = Unit
                    override fun onSpaceCursorStep(direction: Int): Boolean =
                        session.stepSpaceCursor(
                            direction,
                            session.generation
                        ) == EditorOutcome.ACCEPTED

                    override fun onSpaceCursorDragEnd() {
                        session.endSpaceDrag()
                    }

                    override fun onDeleteSwipeStep(direction: Int): Boolean =
                        session.stepDeleteSwipe(
                            direction,
                            session.generation
                        ) == EditorOutcome.ACCEPTED

                    override fun onDeleteSwipeEnd(commit: Boolean) {
                        session.endDeleteSwipe(commit, session.generation)
                    }
                }

                host.keyboardSlot.addView(view)
                view.bindState(state, config, ref, session.generation)
                val h = computeDesiredKeyboardHeightPx(ref, config, 2400)
                view.measure(
                    MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(h, MeasureSpec.AT_MOST),
                )
                view.layout(0, 0, view.measuredWidth, view.measuredHeight)

                // 1. IPC count invariants.
                assertThat(countingConnection.surroundingCalls, equalTo(0))

                countingConnection.resetCounts()
                session.commitText("a", session.generation)
                assertThat(countingConnection.totalIpcs, equalTo(1))
                assertThat(countingConnection.commitCalls, equalTo(1))

                countingConnection.resetCounts()
                session.backspace(session.generation)
                assertThat(
                    countingConnection.totalIpcs,
                    equalTo(2)
                ) // getSurroundingText(0,0,0) + deleteInCodePoints
                assertThat(countingConnection.surroundingCalls, equalTo(1))
                assertThat(countingConnection.deleteCodePointsCalls, equalTo(1))

                countingConnection.resetCounts()
                session.stepSpaceCursor(-1, session.generation)
                assertThat(
                    countingConnection.totalIpcs,
                    equalTo(2)
                ) // getSurroundingText(64,64,0) + setSelection
                session.endSpaceDrag()

                val pwSpec = EditorFieldSpec.fromRaw(
                    android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD,
                    EditorInfo.IME_ACTION_DONE,
                    0,
                    false,
                    0,
                )
                session.onStartInput(pwSpec, -1, -1)
                session.onStartInputView(countingConnection, Locale.US, pwSpec)
                countingConnection.resetCounts()
                session.backspace(session.generation)
                assertThat(countingConnection.surroundingCalls, equalTo(0))
                assertThat(countingConnection.deleteKeyPairCalls, equalTo(1))

                // Restore normal spec for latency/draw benchmarks.
                session.onStartInput(EditorFieldSpec.DEFAULT, 10, 10)
                session.onStartInputView(countingConnection, Locale.US, EditorFieldSpec.DEFAULT)
                view.bindState(state, config, ref, session.generation)

                // 2. Touch-up -> commitText dispatch latency over 1,000 events.
                val geom = view.currentGeometry
                val qx = (geom.visualLeft(0) + geom.visualRight(0)) * 0.5f
                val qy = (geom.visualTop(0) + geom.visualBottom(0)) * 0.5f
                val touchLatenciesNs = LongArray(1_000)
                val baseTime = SystemClock.uptimeMillis()
                commitCount = 0
                for (i in 0 until 1_000) {
                    val down = MotionEvent.obtain(
                        baseTime + i,
                        baseTime + i,
                        MotionEvent.ACTION_DOWN,
                        qx,
                        qy,
                        0
                    )
                    view.dispatchTouchEvent(down)
                    down.recycle()
                    val up = MotionEvent.obtain(
                        baseTime + i,
                        baseTime + i,
                        MotionEvent.ACTION_UP,
                        qx,
                        qy,
                        0
                    )
                    val startNs = System.nanoTime()
                    view.dispatchTouchEvent(up)
                    touchLatenciesNs[i] = System.nanoTime() - startNs
                    up.recycle()
                }
                assertThat(commitCount, equalTo(1_000))
                touchLatenciesNs.sort()

                // 3. Real EditText backspace snapshot+delete latency over 200 calls.
                val editInfo = EditorInfo()
                val realIc = host.singleLineEdit.onCreateInputConnection(editInfo)
                val realSession = EditorSession()
                realSession.onStartInput(EditorFieldSpec.DEFAULT, 0, 0)
                realSession.onStartInputView(
                    PlatformEditorConnection(realIc),
                    Locale.US,
                    EditorFieldSpec.DEFAULT
                )
                realSession.commitText("x".repeat(250), realSession.generation)
                val backspaceNs = LongArray(200)
                for (i in 0 until 200) {
                    val startNs = System.nanoTime()
                    realSession.backspace(realSession.generation)
                    backspaceNs[i] = System.nanoTime() - startNs
                }
                backspaceNs.sort()

                // 4. Canvas frame draw cost over 100 redraws (including layout switch).
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                val drawNs = LongArray(100)
                for (i in 0 until 100) {
                    if (i == 50) {
                        state.onSubtypeChanged(SubtypeId.TH_TH)
                        view.applyStateChange(state, session.generation)
                    }
                    val startNs = System.nanoTime()
                    view.draw(canvas)
                    drawNs[i] = System.nanoTime() - startNs
                }
                bitmap.recycle()
                drawNs.sort()

                Log.i(
                    TAG,
                    "touch_up_to_commit_us p50=${touchLatenciesNs[500] / 1_000} p95=${touchLatenciesNs[950] / 1_000} p99=${touchLatenciesNs[990] / 1_000}",
                )
                Log.i(
                    TAG,
                    "real_backspace_ipc_us p50=${backspaceNs[100] / 1_000} p95=${backspaceNs[190] / 1_000}",
                )
                Log.i(
                    TAG,
                    "canvas_draw_us p50=${drawNs[50] / 1_000} p95=${drawNs[95] / 1_000}",
                )
            }
        }
    }

    private class CountingConnection : EditorConnection {
        var commitCalls = 0
        var deleteCodePointsCalls = 0
        var surroundingCalls = 0
        var setSelectionCalls = 0
        var performActionCalls = 0
        var deleteKeyPairCalls = 0
        var enterKeyPairCalls = 0
        var dpadKeyPairCalls = 0

        val totalIpcs: Int
            get() = commitCalls + deleteCodePointsCalls + surroundingCalls +
                    setSelectionCalls + performActionCalls + deleteKeyPairCalls + enterKeyPairCalls + dpadKeyPairCalls

        fun resetCounts() {
            commitCalls = 0
            deleteCodePointsCalls = 0
            surroundingCalls = 0
            setSelectionCalls = 0
            performActionCalls = 0
            deleteKeyPairCalls = 0
            enterKeyPairCalls = 0
            dpadKeyPairCalls = 0
        }

        override fun commitText(text: String, newCursorPosition: Int): Boolean {
            commitCalls++
            return true
        }

        override fun deleteSurroundingTextInCodePoints(
            beforeLength: Int,
            afterLength: Int
        ): Boolean {
            deleteCodePointsCalls++
            return true
        }

        override fun getSurroundingText(
            beforeLength: Int,
            afterLength: Int,
            flags: Int
        ): SurroundingSnapshot {
            surroundingCalls++
            return SurroundingSnapshot("abcdefghij", 5, 5, 0)
        }

        override fun setSelection(start: Int, end: Int): Boolean {
            setSelectionCalls++
            return true
        }

        override fun performEditorAction(editorAction: Int): Boolean {
            performActionCalls++
            return true
        }

        override fun sendDeleteKeyPair(): Boolean {
            deleteKeyPairCalls++
            return true
        }

        override fun sendEnterKeyPair(): Boolean {
            enterKeyPairCalls++
            return true
        }

        override fun sendDpadKeyPair(direction: Int): Boolean {
            dpadKeyPairCalls++
            return true
        }
    }

    private companion object {
        const val TAG = "KeybareBench"
    }
}
