package io.github.nathawatc.keybare

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View.MeasureSpec
import android.view.inputmethod.EditorInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.MatcherAssert.assertThat
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class KeyboardViewInstrumentedTest {
    @Test
    fun keyboardViewMotionEventsHandleSecondPointerAndSpaceDragSuppression() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val host = ImeTestHostFixture(activity)
                val committed = ArrayList<String>()
                val spaceSteps = ArrayList<Int>()
                val state = KeyboardState().apply {
                    onStartInput(EditorFieldSpec.DEFAULT, SubtypeId.EN_US)
                }
                val ref = ReferenceMetrics(1080, 2400, isLandscape = false)
                val config = Config()

                val view = KeyboardView(activity)
                view.actionListener = object : KeyboardActionListener {
                    override fun onCommitText(text: String, keyKind: Byte) {
                        committed.add(text)
                    }

                    override fun onDelete(): Boolean = true
                    override fun onEnter() = Unit
                    override fun onShiftTap() = Unit
                    override fun onToggleSymbols() = Unit
                    override fun onToggleLanguage() = Unit
                    override fun onPaste() = Unit
                    override fun onTogglePhoneSymbols() = Unit
                    override fun onSpaceCursorStep(direction: Int): Boolean {
                        spaceSteps.add(direction)
                        return false
                    }

                    override fun onSpaceCursorDragEnd() = Unit
                    override fun onDeleteSwipeStep(direction: Int): Boolean = false
                    override fun onDeleteSwipeEnd(commit: Boolean) = Unit
                }

                host.keyboardSlot.addView(view)
                view.bindState(state, config, ref, generation = 1)
                val h = computeDesiredKeyboardHeightPx(ref, config, 2400)
                view.measure(
                    MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(h, MeasureSpec.AT_MOST),
                )
                view.layout(0, 0, view.measuredWidth, view.measuredHeight)

                val geom = view.currentGeometry
                val qx = (geom.visualLeft(0) + geom.visualRight(0)) * 0.5f
                val qy = (geom.visualTop(0) + geom.visualBottom(0)) * 0.5f

                // Normal single tap on 'q'.
                val t0 = SystemClock.uptimeMillis()
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        t0,
                        t0,
                        MotionEvent.ACTION_DOWN,
                        qx,
                        qy,
                        0
                    )
                )
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        t0,
                        t0 + 20,
                        MotionEvent.ACTION_UP,
                        qx,
                        qy,
                        0
                    )
                )
                assertThat(committed, equalTo(listOf("q")))

                // Two-finger rollover typing: down 'q' -> pointer down 'w' -> pointer up 'q' -> up 'w' commits ['q', 'w'].
                committed.clear()
                val wx = (geom.visualLeft(1) + geom.visualRight(1)) * 0.5f
                val wy = (geom.visualTop(1) + geom.visualBottom(1)) * 0.5f
                val props = arrayOf(
                    MotionEvent.PointerProperties().apply { id = 0 },
                    MotionEvent.PointerProperties().apply { id = 1 },
                )
                val coords = arrayOf(
                    MotionEvent.PointerCoords().apply { x = qx; y = qy },
                    MotionEvent.PointerCoords().apply { x = wx; y = wy },
                )
                val t1 = SystemClock.uptimeMillis()
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        t1,
                        t1,
                        MotionEvent.ACTION_DOWN,
                        qx,
                        qy,
                        0
                    )
                )
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        t1,
                        t1 + 10,
                        MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                        2,
                        props,
                        coords,
                        0,
                        0,
                        1f,
                        1f,
                        0,
                        0,
                        0,
                        0,
                    ),
                )
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        t1,
                        t1 + 20,
                        MotionEvent.ACTION_POINTER_UP or (0 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                        2,
                        props,
                        coords,
                        0,
                        0,
                        1f,
                        1f,
                        0,
                        0,
                        0,
                        0,
                    ),
                )
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        t1,
                        t1 + 30,
                        MotionEvent.ACTION_UP,
                        1,
                        arrayOf(props[1]),
                        arrayOf(coords[1]),
                        0,
                        0,
                        1f,
                        1f,
                        0,
                        0,
                        0,
                        0,
                    ),
                )
                assertThat(committed, equalTo(listOf("q", "w")))
                assertThat(view.isKeyPreviewShowing(), equalTo(false))

                // Reverse release order: down 'q' (id=0) -> pointer down 'w' (id=1) -> pointer up 'w' (id=1) -> up 'q' (id=0).
                committed.clear()
                val tReverse = SystemClock.uptimeMillis()
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        tReverse,
                        tReverse,
                        MotionEvent.ACTION_DOWN,
                        qx,
                        qy,
                        0
                    )
                )
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        tReverse,
                        tReverse + 10,
                        MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                        2,
                        props,
                        coords,
                        0,
                        0,
                        1f,
                        1f,
                        0,
                        0,
                        0,
                        0,
                    ),
                )
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        tReverse,
                        tReverse + 20,
                        MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                        2,
                        props,
                        coords,
                        0,
                        0,
                        1f,
                        1f,
                        0,
                        0,
                        0,
                        0,
                    ),
                )
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        tReverse,
                        tReverse + 30,
                        MotionEvent.ACTION_UP,
                        1,
                        arrayOf(props[0]),
                        arrayOf(coords[0]),
                        0,
                        0,
                        1f,
                        1f,
                        0,
                        0,
                        0,
                        0,
                    ),
                )
                assertThat(committed, equalTo(listOf("q", "w")))
                assertThat(view.isKeyPreviewShowing(), equalTo(false))

                // Space drag past threshold suppresses space commit even when cursor step returns false.
                committed.clear()
                val spaceIdx =
                    (0 until Layouts.EN_BASE.keyCount).first { Layouts.EN_BASE.kind(it) == LayoutSpec.KEY_SPACE }
                val sx = (geom.visualLeft(spaceIdx) + geom.visualRight(spaceIdx)) * 0.5f
                val sy = (geom.visualTop(spaceIdx) + geom.visualBottom(spaceIdx)) * 0.5f
                val t2 = SystemClock.uptimeMillis()
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        t2,
                        t2,
                        MotionEvent.ACTION_DOWN,
                        sx,
                        sy,
                        0
                    )
                )
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        t2,
                        t2 + 10,
                        MotionEvent.ACTION_MOVE,
                        sx + 120f,
                        sy,
                        0
                    )
                )
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        t2,
                        t2 + 20,
                        MotionEvent.ACTION_UP,
                        sx + 120f,
                        sy,
                        0
                    )
                )
                assertThat(spaceSteps, equalTo(listOf(1)))
                assertThat(committed.isEmpty(), equalTo(true))
            }
        }
    }

    @Test
    fun languageKeyTapTogglesBetweenEnglishThaiAndFromSymbols() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val host = ImeTestHostFixture(activity)
                val state = KeyboardState().apply {
                    onStartInput(EditorFieldSpec.DEFAULT, SubtypeId.EN_US)
                }
                val ref = ReferenceMetrics(1080, 2400, isLandscape = false)
                val config = Config()

                val view = KeyboardView(activity)
                view.actionListener = object : KeyboardActionListener {
                    override fun onCommitText(text: String, keyKind: Byte) = Unit
                    override fun onDelete(): Boolean = false
                    override fun onEnter() = Unit
                    override fun onShiftTap() = Unit
                    override fun onToggleSymbols() {
                        state.onToggleSymbols()
                        view.applyStateChange(state, generation = 1)
                    }

                    override fun onToggleLanguage() {
                        if (state.onToggleLanguage()) {
                            view.applyStateChange(state, generation = 1)
                        }
                    }

                    override fun onPaste() = Unit
                    override fun onTogglePhoneSymbols() = Unit
                    override fun onSpaceCursorStep(direction: Int): Boolean = false
                    override fun onSpaceCursorDragEnd() = Unit
                    override fun onDeleteSwipeStep(direction: Int): Boolean = false
                    override fun onDeleteSwipeEnd(commit: Boolean) = Unit
                }

                host.keyboardSlot.addView(view)
                view.bindState(state, config, ref, generation = 1)
                val h = computeDesiredKeyboardHeightPx(ref, config, 2400)
                view.measure(
                    MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(h, MeasureSpec.AT_MOST),
                )
                view.layout(0, 0, view.measuredWidth, view.measuredHeight)

                fun tapKey(kind: Byte) {
                    val spec = view.currentLayoutSpec
                    val geom = view.currentGeometry
                    val keyIdx = (0 until spec.keyCount).first { spec.kind(it) == kind }
                    val kx = (geom.visualLeft(keyIdx) + geom.visualRight(keyIdx)) * 0.5f
                    val ky = (geom.visualTop(keyIdx) + geom.visualBottom(keyIdx)) * 0.5f
                    val t = SystemClock.uptimeMillis()
                    view.dispatchTouchEvent(
                        MotionEvent.obtain(
                            t,
                            t,
                            MotionEvent.ACTION_DOWN,
                            kx,
                            ky,
                            0
                        )
                    )
                    view.dispatchTouchEvent(
                        MotionEvent.obtain(
                            t,
                            t + 20,
                            MotionEvent.ACTION_UP,
                            kx,
                            ky,
                            0
                        )
                    )
                }

                assertThat(view.currentLayoutSpec.id, equalTo("EN_BASE"))
                tapKey(LayoutSpec.KEY_LANGUAGE)
                assertThat(view.currentLayoutSpec.id, equalTo("TH_BASE"))

                tapKey(LayoutSpec.KEY_LANGUAGE)
                assertThat(view.currentLayoutSpec.id, equalTo("EN_BASE"))

                tapKey(LayoutSpec.KEY_SYMBOLS)
                assertThat(view.currentLayoutSpec.id, equalTo("SYM_BASE"))

                tapKey(LayoutSpec.KEY_LANGUAGE)
                assertThat(view.currentLayoutSpec.id, equalTo("TH_BASE"))
            }
        }
    }

    @Test
    fun showNumberRowRendersFiveRowEnglishAndSixRowThaiCleanly() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val host = ImeTestHostFixture(activity)
                val state = KeyboardState().apply {
                    onStartInput(EditorFieldSpec.DEFAULT, SubtypeId.EN_US)
                }
                val ref = ReferenceMetrics(1080, 2400, isLandscape = false)
                val config = Config(showNumberRow = true, showSpecialChars = true)

                val view = KeyboardView(activity)
                host.keyboardSlot.addView(view)
                view.bindState(state, config, ref, generation = 1)
                view.measure(
                    MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(2400, MeasureSpec.AT_MOST),
                )
                view.layout(0, 0, view.measuredWidth, view.measuredHeight)

                assertThat(view.currentLayoutSpec.id, equalTo("EN_BASE_NUM"))
                assertThat(view.currentLayoutSpec.rowCount, equalTo(5))
                assertThat(view.currentGeometry.isUsable, equalTo(true))
                val qIdx = (0 until view.currentLayoutSpec.keyCount).first {
                    view.currentLayoutSpec.primaryOutput(it) == "q"
                }
                val aIdx = (0 until view.currentLayoutSpec.keyCount).first {
                    view.currentLayoutSpec.primaryOutput(it) == "a"
                }
                val zIdx = (0 until view.currentLayoutSpec.keyCount).first {
                    view.currentLayoutSpec.primaryOutput(it) == "z"
                }
                assertThat(view.currentFittedLabels.hintLabels[qIdx], equalTo("_"))
                assertThat(view.currentFittedLabels.hintLabels[aIdx], equalTo("@"))
                assertThat(view.currentFittedLabels.hintLabels[zIdx], equalTo("*"))

                state.onToggleLanguage()
                view.applyStateChange(state, generation = 1)
                assertThat(view.currentLayoutSpec.id, equalTo("TH_BASE_NUM"))
                assertThat(view.currentLayoutSpec.rowCount, equalTo(6))
                assertThat(view.currentGeometry.isUsable, equalTo(true))
                assertThat(view.currentFittedLabels.hintLabels[0], equalTo("\u0E51"))
            }
        }
    }

    @Test
    fun contextualPunctuationUpdatesLabelPreviewCommitAndAccessibilityAcrossLanguages() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val hostFixture = ImeTestHostFixture(activity)
                val commits = ArrayList<String>()
                val state = KeyboardState()
                val ref = ReferenceMetrics(1080, 2400, isLandscape = false)
                val config = Config()

                val view = KeyboardView(activity)
                view.actionListener = object : KeyboardActionListener {
                    override fun onCommitText(text: String, keyKind: Byte) {
                        commits.add(text)
                    }

                    override fun onDelete(): Boolean = true
                    override fun onEnter() = Unit
                    override fun onShiftTap() = Unit
                    override fun onToggleSymbols() = Unit
                    override fun onToggleLanguage() = Unit
                    override fun onPaste() = Unit
                    override fun onTogglePhoneSymbols() = Unit
                    override fun onSpaceCursorStep(direction: Int): Boolean = false
                    override fun onSpaceCursorDragEnd() = Unit
                    override fun onDeleteSwipeStep(direction: Int): Boolean = false
                    override fun onDeleteSwipeEnd(commit: Boolean) = Unit
                }

                hostFixture.keyboardSlot.addView(view)
                val h = computeDesiredKeyboardHeightPx(ref, config, 2400) +
                        (120 * view.resources.displayMetrics.density).toInt()

                val cases = listOf(
                    (android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI) to "/",
                    (android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS) to "@",
                    (android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS) to "@",
                    (android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_NORMAL) to ",",
                )
                val provider = view.accessibilityNodeProvider as KeyboardAccessibilityProvider
                var gen = 1

                for (subtype in listOf(SubtypeId.EN_US, SubtypeId.TH_TH)) {
                    for ((inputType, expected) in cases) {
                        val info = EditorInfo().apply { this.inputType = inputType }
                        val fieldSpec = EditorFieldSpec.fromEditorInfo(info)
                        state.onStartInput(fieldSpec, subtype)
                        view.bindState(state, config, ref, generation = gen++)
                        view.measure(
                            MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY),
                            MeasureSpec.makeMeasureSpec(h, MeasureSpec.AT_MOST),
                        )
                        view.layout(0, 0, view.measuredWidth, view.measuredHeight)

                        val layout = view.currentLayoutSpec
                        val ctxIdx =
                            (0 until layout.keyCount).single { layout.isContextualPunctuation(it) }
                        assertThat(
                            view.currentFittedLabels.primaryLabels[ctxIdx],
                            equalTo(expected)
                        )

                        val nodeId = KeyboardAccessibilityProvider.encodePrimaryId(
                            view.currentLayoutEpoch,
                            ctxIdx,
                        )
                        assertThat(
                            provider.createAccessibilityNodeInfo(nodeId)!!.contentDescription.toString(),
                            equalTo(expected),
                        )

                        val geom = view.currentGeometry
                        val cx = (geom.visualLeft(ctxIdx) + geom.visualRight(ctxIdx)) * 0.5f
                        val cy = (geom.visualTop(ctxIdx) + geom.visualBottom(ctxIdx)) * 0.5f
                        val t = SystemClock.uptimeMillis()
                        view.dispatchTouchEvent(
                            MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, cx, cy, 0)
                        )
                        assertThat(view.isKeyPreviewShowing(), equalTo(true))
                        assertThat(view.activePreviewLabel, equalTo(expected))
                        view.dispatchTouchEvent(
                            MotionEvent.obtain(t, t + 20, MotionEvent.ACTION_UP, cx, cy, 0)
                        )
                        assertThat(commits.removeAt(commits.lastIndex), equalTo(expected))
                    }
                }

                // Symbols page comma remains "," even when editor is a URI field.
                val uriSpec = EditorFieldSpec.fromRaw(
                    inputType = android.text.InputType.TYPE_CLASS_TEXT or
                            android.text.InputType.TYPE_TEXT_VARIATION_URI,
                    imeOptions = EditorInfo.IME_ACTION_GO,
                    actionId = 0,
                    hasActionLabel = false,
                )
                state.onStartInput(uriSpec, SubtypeId.EN_US)
                state.onToggleSymbols()
                view.bindState(state, config, ref, generation = gen)
                val symLayout = view.currentLayoutSpec
                val symCommaIdx =
                    (0 until symLayout.keyCount).single { symLayout.primaryOutput(it) == "," }
                assertThat(view.currentFittedLabels.primaryLabels[symCommaIdx], equalTo(","))
                val symGeom = view.currentGeometry
                val sx = (symGeom.visualLeft(symCommaIdx) + symGeom.visualRight(symCommaIdx)) * 0.5f
                val sy = (symGeom.visualTop(symCommaIdx) + symGeom.visualBottom(symCommaIdx)) * 0.5f
                val ts = SystemClock.uptimeMillis()
                view.dispatchTouchEvent(
                    MotionEvent.obtain(ts, ts, MotionEvent.ACTION_DOWN, sx, sy, 0)
                )
                assertThat(view.isKeyPreviewShowing(), equalTo(true))
                assertThat(view.activePreviewLabel, equalTo(","))
                view.dispatchTouchEvent(
                    MotionEvent.obtain(ts, ts + 20, MotionEvent.ACTION_UP, sx, sy, 0)
                )
                assertThat(view.isKeyPreviewShowing(), equalTo(false))
                assertThat(commits.removeAt(commits.lastIndex), equalTo(","))
            }
        }
    }
}
