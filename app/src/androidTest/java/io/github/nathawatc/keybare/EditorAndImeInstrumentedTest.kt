package io.github.nathawatc.keybare

import android.content.Context
import android.graphics.Rect
import android.os.SystemClock
import android.text.Selection
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View.MeasureSpec
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnectionWrapper
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.SurroundingText
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class EditorAndImeInstrumentedTest {
    @Test
    fun realEditTextFieldsAndFailingEditorWorkCorrectly() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            lateinit var host: ImeTestHostFixture
            scenario.onActivity { activity ->
                host = ImeTestHostFixture(activity)
            }
            instrumentation.waitForIdleSync()

            scenario.onActivity {
                val session = EditorSession()

                // 1. Single-line English, Thai combining marks, supplementary emoji, backspace & ICU space drag.
                val info = EditorInfo()
                val ic = host.singleLineEdit.onCreateInputConnection(info)
                val spec = EditorFieldSpec.fromEditorInfo(info)
                session.onStartInput(spec, 0, 0)
                session.onStartInputView(
                    PlatformEditorConnection(ic),
                    Locale.forLanguageTag("th-TH"),
                    spec
                )

                assertEquals(EditorOutcome.ACCEPTED, session.commitText("a", session.generation))
                assertEquals(
                    EditorOutcome.ACCEPTED,
                    session.commitText("\u0E01", session.generation)
                )
                assertEquals(
                    EditorOutcome.ACCEPTED,
                    session.commitText("\u0E49", session.generation)
                )
                assertEquals(
                    EditorOutcome.ACCEPTED,
                    session.commitText("\uD83D\uDE00", session.generation)
                )
                assertEquals("a\u0E01\u0E49\uD83D\uDE00", host.singleLineEdit.text.toString())

                // Step left across 😀 (cursor 5 -> 3), then across ก้ (3 -> 1) using real Android ICU.
                assertEquals(
                    EditorOutcome.ACCEPTED,
                    session.stepSpaceCursor(-1, session.generation)
                )
                assertEquals(3, host.singleLineEdit.selectionStart)
                assertEquals(
                    EditorOutcome.ACCEPTED,
                    session.stepSpaceCursor(-1, session.generation)
                )
                assertEquals(1, host.singleLineEdit.selectionStart)
                session.endSpaceDrag()

                // Move back to end and backspace code points: removes 😀 then combining mark \u0E49.
                Selection.setSelection(host.singleLineEdit.text, host.singleLineEdit.text.length)
                assertEquals(EditorOutcome.ACCEPTED, session.backspace(session.generation))
                assertEquals("a\u0E01\u0E49", host.singleLineEdit.text.toString())
                assertEquals(EditorOutcome.ACCEPTED, session.backspace(session.generation))
                assertEquals("a\u0E01", host.singleLineEdit.text.toString())

                // Selected range deletion via commitText("", 1), then Delete swipe on real EditText.
                Selection.setSelection(host.singleLineEdit.text, 0, 1)
                assertEquals(EditorOutcome.ACCEPTED, session.backspace(session.generation))
                assertEquals("\u0E01", host.singleLineEdit.text.toString())

                Selection.setSelection(host.singleLineEdit.text, 0, host.singleLineEdit.text.length)
                assertEquals(
                    EditorOutcome.ACCEPTED,
                    session.commitText("x\u0E01\u0E49\uD83D\uDE00", session.generation)
                )
                assertEquals(
                    EditorOutcome.ACCEPTED,
                    session.stepDeleteSwipe(-1, session.generation)
                )
                assertEquals(3, host.singleLineEdit.selectionStart)
                assertEquals(5, host.singleLineEdit.selectionEnd)
                assertEquals(
                    EditorOutcome.ACCEPTED,
                    session.stepDeleteSwipe(-1, session.generation)
                )
                assertEquals(1, host.singleLineEdit.selectionStart)
                assertEquals(5, host.singleLineEdit.selectionEnd)
                assertEquals(EditorOutcome.ACCEPTED, session.stepDeleteSwipe(1, session.generation))
                assertEquals(3, host.singleLineEdit.selectionStart)
                assertEquals(
                    EditorOutcome.ACCEPTED,
                    session.endDeleteSwipe(commit = true, session.generation)
                )
                assertEquals("x\u0E01\u0E49", host.singleLineEdit.text.toString())

                // Cancelled Delete swipe restores collapsed cursor without deleting.
                assertEquals(
                    EditorOutcome.ACCEPTED,
                    session.stepDeleteSwipe(-1, session.generation)
                )
                assertEquals(
                    EditorOutcome.ACCEPTED,
                    session.endDeleteSwipe(commit = false, session.generation)
                )
                assertEquals("x\u0E01\u0E49", host.singleLineEdit.text.toString())
                assertEquals(3, host.singleLineEdit.selectionStart)
                assertEquals(3, host.singleLineEdit.selectionEnd)

                // 2. Multiline Enter commits newline.
                val multiInfo = EditorInfo()
                val multiIc = host.multilineEdit.onCreateInputConnection(multiInfo)
                val multiSpec = EditorFieldSpec.fromEditorInfo(multiInfo)
                session.onStartInput(multiSpec, 0, 0)
                session.onStartInputView(PlatformEditorConnection(multiIc), Locale.US, multiSpec)
                assertEquals(
                    EditorOutcome.ACCEPTED,
                    session.commitText("line1", session.generation)
                )
                assertEquals(EditorOutcome.ACCEPTED, session.performEnter(session.generation))
                assertEquals(
                    EditorOutcome.ACCEPTED,
                    session.commitText("line2", session.generation)
                )
                assertEquals("line1\nline2", host.multilineEdit.text.toString())

                // 3. Password field delegates delete and retains no text; cursor drag disabled.
                host.passwordEdit.requestFocus()
                val pwInfo = EditorInfo()
                val rawPwIc = host.passwordEdit.onCreateInputConnection(pwInfo)
                var pwSurroundingCalls = 0
                val pwKeyEvents = ArrayList<Pair<Int, Int>>()
                val pwIc = object : InputConnectionWrapper(rawPwIc, false) {
                    override fun getSurroundingText(
                        beforeLength: Int,
                        afterLength: Int,
                        flags: Int
                    ): SurroundingText? {
                        pwSurroundingCalls++
                        return super.getSurroundingText(beforeLength, afterLength, flags)
                    }

                    override fun sendKeyEvent(event: KeyEvent): Boolean {
                        pwKeyEvents.add(event.action to event.keyCode)
                        // Mirror RemoteInputConnection IPC behavior and deliver directly to the focused EditText.
                        host.passwordEdit.dispatchKeyEvent(event)
                        return true
                    }
                }
                val pwSpec = EditorFieldSpec.fromEditorInfo(pwInfo)
                assertTrue(pwSpec.isSensitive)
                session.onStartInput(pwSpec, 0, 0)
                session.onStartInputView(PlatformEditorConnection(pwIc), Locale.US, pwSpec)
                assertEquals(
                    EditorOutcome.ACCEPTED,
                    session.commitText("secret", session.generation)
                )
                assertEquals(
                    EditorOutcome.ACCEPTED,
                    session.stepSpaceCursor(-1, session.generation)
                )
                session.endSpaceDrag()
                assertEquals(EditorOutcome.ACCEPTED, session.backspace(session.generation))
                assertEquals(0, pwSurroundingCalls)
                assertEquals(
                    listOf(
                        KeyEvent.ACTION_DOWN to KeyEvent.KEYCODE_DPAD_LEFT,
                        KeyEvent.ACTION_UP to KeyEvent.KEYCODE_DPAD_LEFT,
                        KeyEvent.ACTION_DOWN to KeyEvent.KEYCODE_DEL,
                        KeyEvent.ACTION_UP to KeyEvent.KEYCODE_DEL,
                    ),
                    pwKeyEvents,
                )
                assertEquals("secrt", host.passwordEdit.text.toString())

                // 4. Failing custom editor rejects without IME ever calling closeConnection().
                val failInfo = EditorInfo()
                val failIc = host.failingEditorView.onCreateInputConnection(failInfo)
                val failSpec = EditorFieldSpec.fromEditorInfo(failInfo)
                session.onStartInput(failSpec, -1, -1)
                session.onStartInputView(PlatformEditorConnection(failIc), Locale.US, failSpec)
                assertEquals(EditorOutcome.REJECTED, session.commitText("x", session.generation))
                assertEquals(EditorOutcome.REJECTED, session.backspace(session.generation))
                assertEquals(EditorOutcome.REJECTED, session.performEnter(session.generation))
                session.onFinishInput()
                assertEquals(0, host.failingEditorView.closeConnectionCount)
            }
        }
    }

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
                assertEquals(listOf("q"), committed)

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
                assertEquals(listOf("q", "w"), committed)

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
                assertEquals(listOf("q", "w"), committed)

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
                assertEquals(listOf(1), spaceSteps)
                assertTrue(committed.isEmpty())
            }
        }
    }

    @Test
    fun deviceProtectedConfigStoreImeMetadataAndSettingsActivityWork() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val deContext = context.createDeviceProtectedStorageContext()
        assertTrue(deContext.isDeviceProtectedStorage)

        val store = ConfigStore(context)
        val original = store.load()
        val prefs = deContext.getSharedPreferences(ConfigStore.PREFS_NAME, Context.MODE_PRIVATE)
        val hadSavedLanguage = prefs.contains(ConfigStore.KEY_ACTIVE_LANGUAGE)
        val originalLanguageRaw = prefs.getString(ConfigStore.KEY_ACTIVE_LANGUAGE, null)
        prefs.edit().clear().apply()

        val updated = Config(
            heightPercent = 40,
            fontScalePercent = 85,
            sidePaddingPercent = 3,
            portraitBottomPaddingPercent = 2,
            landscapeBottomPaddingPercent = 6,
            showNumberRow = true,
            showSpecialChars = false,
            spaceSwipeEnabled = false,
            deleteSwipeEnabled = false,
        )
        store.save(updated)
        assertEquals(updated, store.load())

        // Verify preference file contains ONLY the nine configuration keys + optional active_language (no user text).
        val configKeys = setOf(
            ConfigStore.KEY_HEIGHT_PERCENT,
            ConfigStore.KEY_FONT_SCALE_PERCENT,
            ConfigStore.KEY_SIDE_PADDING_PERCENT,
            ConfigStore.KEY_PORTRAIT_BOTTOM_PADDING_PERCENT,
            ConfigStore.KEY_LANDSCAPE_BOTTOM_PADDING_PERCENT,
            ConfigStore.KEY_SHOW_NUMBER_ROW,
            ConfigStore.KEY_SHOW_SPECIAL_CHARS,
            ConfigStore.KEY_SPACE_SWIPE_ENABLED,
            ConfigStore.KEY_DELETE_SWIPE_ENABLED,
        )
        assertEquals(configKeys, prefs.all.keys)
        store.saveActiveLanguage(SubtypeId.TH_TH)
        assertEquals(SubtypeId.TH_TH, store.loadActiveLanguage(SubtypeId.EN_US))
        store.saveActiveLanguage(SubtypeId.EN_US)
        assertEquals(SubtypeId.EN_US, store.loadActiveLanguage(SubtypeId.TH_TH))
        assertEquals(configKeys + ConfigStore.KEY_ACTIVE_LANGUAGE, prefs.all.keys)
        prefs.edit().clear().apply()
        store.save(original)
        if (hadSavedLanguage && originalLanguageRaw != null) {
            prefs.edit().putString(ConfigStore.KEY_ACTIVE_LANGUAGE, originalLanguageRaw).apply()
        }

        // Verify IME service exposes the single universal ASCII-capable keyboard subtype.
        val imm = context.getSystemService(InputMethodManager::class.java)
        val imi = imm.inputMethodList.first { it.packageName == context.packageName }
        assertEquals(1, imi.subtypeCount)
        val subtype = imi.getSubtypeAt(0)
        assertEquals("keyboard", subtype.mode)
        assertTrue(subtype.isAsciiCapable)

        // Launch SettingsActivity cleanly.
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertFalse(activity.isFinishing)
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

                assertEquals("EN_BASE", view.currentLayoutSpec.id)
                tapKey(LayoutSpec.KEY_LANGUAGE)
                assertEquals("TH_BASE", view.currentLayoutSpec.id)

                tapKey(LayoutSpec.KEY_LANGUAGE)
                assertEquals("EN_BASE", view.currentLayoutSpec.id)

                tapKey(LayoutSpec.KEY_SYMBOLS)
                assertEquals("SYM_BASE", view.currentLayoutSpec.id)

                tapKey(LayoutSpec.KEY_LANGUAGE)
                assertEquals("TH_BASE", view.currentLayoutSpec.id)
            }
        }
    }

    @Test
    fun popupHeadroomPlacesRow0PopupAboveKeyAndPreselectsFirstSecondary() {
        val committed = ArrayList<String>()
        lateinit var view: KeyboardView
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val host = ImeTestHostFixture(activity)
                val state = KeyboardState().apply {
                    onStartInput(EditorFieldSpec.DEFAULT, SubtypeId.EN_US)
                }
                val ref = ReferenceMetrics(1080, 2400, isLandscape = false)
                val config = Config()

                view = KeyboardView(activity)
                view.actionListener = object : KeyboardActionListener {
                    override fun onCommitText(text: String, keyKind: Byte) {
                        committed.add(text)
                    }

                    override fun onDelete(): Boolean = false
                    override fun onEnter() = Unit
                    override fun onShiftTap() = Unit
                    override fun onToggleSymbols() = Unit
                    override fun onToggleLanguage() = Unit
                    override fun onTogglePhoneSymbols() = Unit
                    override fun onSpaceCursorStep(direction: Int): Boolean = false
                    override fun onSpaceCursorDragEnd() = Unit
                    override fun onDeleteSwipeStep(direction: Int): Boolean = false
                    override fun onDeleteSwipeEnd(commit: Boolean) = Unit
                }

                host.keyboardSlot.addView(view)
                view.bindState(state, config, ref, generation = 1)
                view.measure(
                    MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(2400, MeasureSpec.AT_MOST),
                )
                view.layout(0, 0, view.measuredWidth, view.measuredHeight)
            }

            val instrumentation = InstrumentationRegistry.getInstrumentation()
            var qx = 0f
            var qy = 0f
            var qVisualTop = 0
            scenario.onActivity {
                val geom = view.currentGeometry
                assertTrue(geom.interactiveTop > 0)
                qVisualTop = geom.visualTop(0)
                qx = (geom.visualLeft(0) + geom.visualRight(0)) * 0.5f
                qy = (geom.visualTop(0) + geom.visualBottom(0)) * 0.5f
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
            }

            SystemClock.sleep(430L)
            instrumentation.waitForIdleSync()

            scenario.onActivity {
                assertTrue(view.isSecondaryPanelShowing())
                val panelRect = Rect()
                assertTrue(view.copySecondaryPanelRect(panelRect))
                assertTrue(
                    "Expected popup above row 0 key ($panelRect vs top=$qVisualTop)",
                    panelRect.top >= 0 && panelRect.bottom < qVisualTop
                )
                assertEquals(0, view.openPanelSelectedIndex)
                val tUp = SystemClock.uptimeMillis()
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        tUp - 430L,
                        tUp,
                        MotionEvent.ACTION_UP,
                        qx,
                        qy,
                        0
                    )
                )
                assertEquals(listOf("1"), committed)
            }

            // Long-pressing '.' selects '?' (index 0) placed directly above '.'.
            committed.clear()
            var px = 0f
            var py = 0f
            var periodCenterX = 0
            var periodVisualTop = 0
            scenario.onActivity {
                val spec = view.currentLayoutSpec
                val geom = view.currentGeometry
                val periodIdx = (0 until spec.keyCount).first { spec.primaryOutput(it) == "." }
                periodCenterX = (geom.visualLeft(periodIdx) + geom.visualRight(periodIdx)) / 2
                periodVisualTop = geom.visualTop(periodIdx)
                px = periodCenterX.toFloat()
                py = (geom.visualTop(periodIdx) + geom.visualBottom(periodIdx)) * 0.5f
                val t0 = SystemClock.uptimeMillis()
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        t0,
                        t0,
                        MotionEvent.ACTION_DOWN,
                        px,
                        py,
                        0
                    )
                )
            }

            SystemClock.sleep(430L)
            instrumentation.waitForIdleSync()

            scenario.onActivity {
                assertTrue(view.isSecondaryPanelShowing())
                assertEquals(0, view.openPanelSelectedIndex)
                val panelRect = Rect()
                assertTrue(view.copySecondaryPanelRect(panelRect))
                assertTrue(panelRect.bottom < periodVisualTop)
                val sec0Rect = Rect()
                assertTrue(view.copySecondaryCellRect(0, sec0Rect))
                assertTrue(
                    "First secondary cell $sec0Rect should lie directly above anchor center $periodCenterX",
                    periodCenterX in sec0Rect.left..sec0Rect.right,
                )
                val tUp = SystemClock.uptimeMillis()
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        tUp - 430L,
                        tUp,
                        MotionEvent.ACTION_UP,
                        px,
                        py,
                        0
                    )
                )
                assertEquals(listOf("?"), committed)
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

                assertEquals("EN_BASE_NUM", view.currentLayoutSpec.id)
                assertEquals(5, view.currentLayoutSpec.rowCount)
                assertTrue(view.currentGeometry.isUsable)
                val qIdx = (0 until view.currentLayoutSpec.keyCount).first {
                    view.currentLayoutSpec.primaryOutput(it) == "q"
                }
                val aIdx = (0 until view.currentLayoutSpec.keyCount).first {
                    view.currentLayoutSpec.primaryOutput(it) == "a"
                }
                val zIdx = (0 until view.currentLayoutSpec.keyCount).first {
                    view.currentLayoutSpec.primaryOutput(it) == "z"
                }
                assertEquals("_", view.currentFittedLabels.hintLabels[qIdx])
                assertEquals("@", view.currentFittedLabels.hintLabels[aIdx])
                assertEquals("*", view.currentFittedLabels.hintLabels[zIdx])

                state.onToggleLanguage()
                view.applyStateChange(state, generation = 1)
                assertEquals("TH_BASE_NUM", view.currentLayoutSpec.id)
                assertEquals(6, view.currentLayoutSpec.rowCount)
                assertTrue(view.currentGeometry.isUsable)
                assertEquals("\u0E51", view.currentFittedLabels.hintLabels[0])
            }
        }
    }

    @Test
    fun transientKeyPressPreviewShowsDismissesAndSeparatesFromPanelAndRollover() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            lateinit var view: KeyboardView
            val committed = ArrayList<String>()
            var initialHeight = 0
            var initialInteractiveTop = 0

            scenario.onActivity { activity ->
                val host = ImeTestHostFixture(activity)
                val state = KeyboardState().apply {
                    onStartInput(EditorFieldSpec.DEFAULT, SubtypeId.EN_US)
                }
                val ref = ReferenceMetrics(1080, 2400, isLandscape = false)
                val config = Config()

                view = KeyboardView(activity)
                view.actionListener = object : KeyboardActionListener {
                    override fun onCommitText(text: String, keyKind: Byte) {
                        committed.add(text)
                    }

                    override fun onDelete(): Boolean = true
                    override fun onEnter() = Unit
                    override fun onShiftTap() = Unit
                    override fun onToggleSymbols() = Unit
                    override fun onToggleLanguage() = Unit
                    override fun onTogglePhoneSymbols() = Unit
                    override fun onSpaceCursorStep(direction: Int): Boolean = false
                    override fun onSpaceCursorDragEnd() = Unit
                    override fun onDeleteSwipeStep(direction: Int): Boolean = false
                    override fun onDeleteSwipeEnd(commit: Boolean) = Unit
                }

                host.keyboardSlot.addView(view)
                view.bindState(state, config, ref, generation = 1)
                val h = computeDesiredKeyboardHeightPx(ref, config, 2400) +
                        (120 * activity.resources.displayMetrics.density).toInt()
                view.measure(
                    MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(h, MeasureSpec.AT_MOST),
                )
                view.layout(0, 0, view.measuredWidth, view.measuredHeight)
                initialHeight = view.height
                initialInteractiveTop = view.currentGeometry.interactiveTop

                val geom = view.currentGeometry
                val spec = view.currentLayoutSpec

                // 1. Pressing 'q' (row 0) shows preview inside bounds above 'q' without resizing view.
                val qx = (geom.visualLeft(0) + geom.visualRight(0)) * 0.5f
                val qy = (geom.visualTop(0) + geom.visualBottom(0)) * 0.5f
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
                assertTrue(view.isKeyPreviewShowing())
                assertEquals(0, view.activePreviewKeyIndex)
                val previewRect = Rect()
                assertTrue(view.copyKeyPreviewRect(previewRect))
                assertTrue(previewRect.top >= 0 && previewRect.top < geom.visualTop(0))
                assertTrue(previewRect.right <= view.width && previewRect.bottom <= view.height)
                assertEquals(initialHeight, view.height)
                assertEquals(initialInteractiveTop, view.currentGeometry.interactiveTop)

                // Release stays visible transiently until timer fires.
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
                assertEquals(listOf("q"), committed)
                assertTrue(view.isKeyPreviewShowing())
            }

            SystemClock.sleep(110L)
            instrumentation.waitForIdleSync()

            scenario.onActivity {
                assertFalse(
                    "Expected key preview to dismiss after delay",
                    view.isKeyPreviewShowing()
                )

                // 2. Functional keys & spacebar show no preview.
                val geom = view.currentGeometry
                val spec = view.currentLayoutSpec
                val noPreviewKinds = listOf(
                    LayoutSpec.KEY_SPACE,
                    LayoutSpec.KEY_DELETE,
                    LayoutSpec.KEY_SHIFT,
                    LayoutSpec.KEY_ENTER,
                )
                for (kind in noPreviewKinds) {
                    val idx = (0 until spec.keyCount).first { spec.kind(it) == kind }
                    val kx = (geom.visualLeft(idx) + geom.visualRight(idx)) * 0.5f
                    val ky = (geom.visualTop(idx) + geom.visualBottom(idx)) * 0.5f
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
                    assertFalse("No preview expected for kind $kind", view.isKeyPreviewShowing())
                    view.dispatchTouchEvent(
                        MotionEvent.obtain(
                            t,
                            t + 10,
                            MotionEvent.ACTION_UP,
                            kx,
                            ky,
                            0
                        )
                    )
                    assertFalse(view.isKeyPreviewShowing())
                }

                // 3. Long press on 'q' switches cleanly from preview to secondary panel.
                val qx = (geom.visualLeft(0) + geom.visualRight(0)) * 0.5f
                val qy = (geom.visualTop(0) + geom.visualBottom(0)) * 0.5f
                val tl = SystemClock.uptimeMillis()
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        tl,
                        tl,
                        MotionEvent.ACTION_DOWN,
                        qx,
                        qy,
                        0
                    )
                )
                assertTrue(view.isKeyPreviewShowing())
            }

            SystemClock.sleep(430L)
            instrumentation.waitForIdleSync()

            scenario.onActivity {
                assertTrue(view.isSecondaryPanelShowing())
                assertFalse(
                    "Preview must hide when secondary panel opens",
                    view.isKeyPreviewShowing()
                )
                assertEquals(initialHeight, view.height)
                assertEquals(initialInteractiveTop, view.currentGeometry.interactiveTop)
                view.resetInteraction()
                assertFalse(view.isSecondaryPanelShowing())
                assertFalse(view.isKeyPreviewShowing())

                // 4. Two-finger rollover transfers preview cleanly, and rollover to Space clears it.
                val geom = view.currentGeometry
                val spec = view.currentLayoutSpec
                val qx = (geom.visualLeft(0) + geom.visualRight(0)) * 0.5f
                val qy = (geom.visualTop(0) + geom.visualBottom(0)) * 0.5f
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
                committed.clear()
                val t = SystemClock.uptimeMillis()
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        t,
                        t,
                        MotionEvent.ACTION_DOWN,
                        qx,
                        qy,
                        0
                    )
                )
                assertEquals(0, view.activePreviewKeyIndex)
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        t,
                        t + 10,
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
                assertEquals(1, view.activePreviewKeyIndex)
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        t,
                        t + 20,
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
                assertEquals(1, view.activePreviewKeyIndex)
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        t,
                        t + 30,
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
                assertEquals(listOf("q", "w"), committed)

                // Rollover from 'q' to Space clears preview immediately.
                val spaceIdx =
                    (0 until spec.keyCount).first { spec.kind(it) == LayoutSpec.KEY_SPACE }
                val sx = (geom.visualLeft(spaceIdx) + geom.visualRight(spaceIdx)) * 0.5f
                val sy = (geom.visualTop(spaceIdx) + geom.visualBottom(spaceIdx)) * 0.5f
                val spCoords = arrayOf(
                    MotionEvent.PointerCoords().apply { x = qx; y = qy },
                    MotionEvent.PointerCoords().apply { x = sx; y = sy },
                )
                val ts = SystemClock.uptimeMillis()
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        ts,
                        ts,
                        MotionEvent.ACTION_DOWN,
                        qx,
                        qy,
                        0
                    )
                )
                assertTrue(view.isKeyPreviewShowing())
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        ts,
                        ts + 10,
                        MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                        2,
                        props,
                        spCoords,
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
                assertFalse(view.isKeyPreviewShowing())
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        ts,
                        ts + 20,
                        MotionEvent.ACTION_CANCEL,
                        sx,
                        sy,
                        0
                    )
                )
                assertFalse(view.isKeyPreviewShowing())

                // 5. ACTION_CANCEL and resetInteraction clear preview immediately.
                val tc = SystemClock.uptimeMillis()
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        tc,
                        tc,
                        MotionEvent.ACTION_DOWN,
                        qx,
                        qy,
                        0
                    )
                )
                assertTrue(view.isKeyPreviewShowing())
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        tc,
                        tc + 10,
                        MotionEvent.ACTION_CANCEL,
                        qx,
                        qy,
                        0
                    )
                )
                assertFalse(view.isKeyPreviewShowing())

                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        tc,
                        tc + 20,
                        MotionEvent.ACTION_DOWN,
                        qx,
                        qy,
                        0
                    )
                )
                assertTrue(view.isKeyPreviewShowing())
                view.resetInteraction()
                assertFalse(view.isKeyPreviewShowing())
            }
        }
    }
}
