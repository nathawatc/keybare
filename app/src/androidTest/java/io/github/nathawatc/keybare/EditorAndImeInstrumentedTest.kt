package io.github.nathawatc.keybare

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.CoreMatchers.nullValue
import org.hamcrest.MatcherAssert.assertThat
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
                session.onStartInput(spec)
                session.onStartInputView(
                    PlatformEditorConnection(ic),
                    Locale.forLanguageTag("th-TH"),
                    spec
                )

                assertThat(
                    session.commitText("a", session.generation),
                    equalTo(EditorOutcome.ACCEPTED),
                )
                assertThat(
                    session.commitText("\u0E01", session.generation),
                    equalTo(EditorOutcome.ACCEPTED),
                )
                assertThat(
                    session.commitText("\u0E49", session.generation),
                    equalTo(EditorOutcome.ACCEPTED),
                )
                assertThat(
                    session.commitText("\uD83D\uDE00", session.generation),
                    equalTo(EditorOutcome.ACCEPTED),
                )
                assertThat(
                    host.singleLineEdit.text.toString(),
                    equalTo("a\u0E01\u0E49\uD83D\uDE00"),
                )

                // Step left across 😀 (cursor 5 -> 3), then across ก้ (3 -> 1) using real Android ICU.
                assertThat(
                    session.stepSpaceCursor(-1, session.generation),
                    equalTo(EditorOutcome.ACCEPTED),
                )
                assertThat(host.singleLineEdit.selectionStart, equalTo(3))
                assertThat(
                    session.stepSpaceCursor(-1, session.generation),
                    equalTo(EditorOutcome.ACCEPTED),
                )
                assertThat(host.singleLineEdit.selectionStart, equalTo(1))
                session.endSpaceDrag()

                // Move back to end and backspace code points: removes 😀 then combining mark \u0E49.
                Selection.setSelection(host.singleLineEdit.text, host.singleLineEdit.text.length)
                assertThat(session.backspace(session.generation), equalTo(EditorOutcome.ACCEPTED))
                assertThat(host.singleLineEdit.text.toString(), equalTo("a\u0E01\u0E49"))
                assertThat(session.backspace(session.generation), equalTo(EditorOutcome.ACCEPTED))
                assertThat(host.singleLineEdit.text.toString(), equalTo("a\u0E01"))

                // Selected range deletion via commitText("", 1), then Delete swipe on real EditText.
                Selection.setSelection(host.singleLineEdit.text, 0, 1)
                assertThat(session.backspace(session.generation), equalTo(EditorOutcome.ACCEPTED))
                assertThat(host.singleLineEdit.text.toString(), equalTo("\u0E01"))

                Selection.setSelection(host.singleLineEdit.text, 0, host.singleLineEdit.text.length)
                assertThat(
                    session.commitText("x\u0E01\u0E49\uD83D\uDE00", session.generation),
                    equalTo(EditorOutcome.ACCEPTED),
                )
                assertThat(
                    session.stepDeleteSwipe(-1, session.generation),
                    equalTo(EditorOutcome.ACCEPTED),
                )
                assertThat(host.singleLineEdit.selectionStart, equalTo(3))
                assertThat(host.singleLineEdit.selectionEnd, equalTo(5))
                assertThat(
                    session.stepDeleteSwipe(-1, session.generation),
                    equalTo(EditorOutcome.ACCEPTED),
                )
                assertThat(host.singleLineEdit.selectionStart, equalTo(1))
                assertThat(host.singleLineEdit.selectionEnd, equalTo(5))
                assertThat(
                    session.stepDeleteSwipe(1, session.generation),
                    equalTo(EditorOutcome.ACCEPTED),
                )
                assertThat(host.singleLineEdit.selectionStart, equalTo(3))
                assertThat(
                    session.endDeleteSwipe(commit = true, session.generation),
                    equalTo(EditorOutcome.ACCEPTED),
                )
                assertThat(host.singleLineEdit.text.toString(), equalTo("x\u0E01\u0E49"))

                // Cancelled Delete swipe restores collapsed cursor without deleting.
                assertThat(
                    session.stepDeleteSwipe(-1, session.generation),
                    equalTo(EditorOutcome.ACCEPTED),
                )
                assertThat(
                    session.endDeleteSwipe(commit = false, session.generation),
                    equalTo(EditorOutcome.ACCEPTED),
                )
                assertThat(host.singleLineEdit.text.toString(), equalTo("x\u0E01\u0E49"))
                assertThat(host.singleLineEdit.selectionStart, equalTo(3))
                assertThat(host.singleLineEdit.selectionEnd, equalTo(3))

                // 2. Multiline Enter commits newline.
                val multiInfo = EditorInfo()
                val multiIc = host.multilineEdit.onCreateInputConnection(multiInfo)
                val multiSpec = EditorFieldSpec.fromEditorInfo(multiInfo)
                session.onStartInput(multiSpec)
                session.onStartInputView(PlatformEditorConnection(multiIc), Locale.US, multiSpec)
                assertThat(
                    session.commitText("line1", session.generation),
                    equalTo(EditorOutcome.ACCEPTED),
                )
                assertThat(
                    session.performEnter(session.generation),
                    equalTo(EditorOutcome.ACCEPTED),
                )
                assertThat(
                    session.commitText("line2", session.generation),
                    equalTo(EditorOutcome.ACCEPTED),
                )
                assertThat(host.multilineEdit.text.toString(), equalTo("line1\nline2"))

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
                assertThat(pwSpec.isSensitive, equalTo(true))
                session.onStartInput(pwSpec)
                session.onStartInputView(PlatformEditorConnection(pwIc), Locale.US, pwSpec)
                assertThat(
                    session.commitText("secret", session.generation),
                    equalTo(EditorOutcome.ACCEPTED),
                )
                assertThat(
                    session.stepSpaceCursor(-1, session.generation),
                    equalTo(EditorOutcome.ACCEPTED),
                )
                session.endSpaceDrag()
                assertThat(session.backspace(session.generation), equalTo(EditorOutcome.ACCEPTED))
                assertThat(pwSurroundingCalls, equalTo(0))
                assertThat(
                    pwKeyEvents,
                    equalTo(
                        listOf(
                            KeyEvent.ACTION_DOWN to KeyEvent.KEYCODE_DPAD_LEFT,
                            KeyEvent.ACTION_UP to KeyEvent.KEYCODE_DPAD_LEFT,
                            KeyEvent.ACTION_DOWN to KeyEvent.KEYCODE_DEL,
                            KeyEvent.ACTION_UP to KeyEvent.KEYCODE_DEL,
                        )
                    ),
                )
                assertThat(host.passwordEdit.text.toString(), equalTo("secrt"))

                // 4. Failing custom editor rejects without IME ever calling closeConnection().
                val failInfo = EditorInfo()
                val failIc = host.failingEditorView.onCreateInputConnection(failInfo)
                val failSpec = EditorFieldSpec.fromEditorInfo(failInfo)
                session.onStartInput(failSpec)
                session.onStartInputView(PlatformEditorConnection(failIc), Locale.US, failSpec)
                assertThat(
                    session.commitText("x", session.generation),
                    equalTo(EditorOutcome.REJECTED),
                )
                assertThat(session.backspace(session.generation), equalTo(EditorOutcome.REJECTED))
                assertThat(
                    session.performEnter(session.generation),
                    equalTo(EditorOutcome.REJECTED),
                )
                session.onFinishInput()
                assertThat(host.failingEditorView.closeConnectionCount, equalTo(0))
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
    fun deviceProtectedConfigStoreImeMetadataAndSettingsActivityWork() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val deContext = context.createDeviceProtectedStorageContext()
        assertThat(deContext.isDeviceProtectedStorage, equalTo(true))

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
        assertThat(store.load(), equalTo(updated))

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
        assertThat(prefs.all.keys, equalTo(configKeys))
        store.saveActiveLanguage(SubtypeId.TH_TH)
        assertThat(store.loadActiveLanguage(SubtypeId.EN_US), equalTo(SubtypeId.TH_TH))
        store.saveActiveLanguage(SubtypeId.EN_US)
        assertThat(store.loadActiveLanguage(SubtypeId.TH_TH), equalTo(SubtypeId.EN_US))
        assertThat(prefs.all.keys, equalTo(configKeys + ConfigStore.KEY_ACTIVE_LANGUAGE))
        prefs.edit().clear().apply()
        store.save(original)
        if (hadSavedLanguage && originalLanguageRaw != null) {
            prefs.edit().putString(ConfigStore.KEY_ACTIVE_LANGUAGE, originalLanguageRaw).apply()
        }

        // Verify IME service exposes the single universal ASCII-capable keyboard subtype
        // and points system IME settings at SettingsActivity without a launcher entry point.
        val imm = context.getSystemService(InputMethodManager::class.java)
        val imi = imm.inputMethodList.first { it.packageName == context.packageName }
        assertThat(imi.subtypeCount, equalTo(1))
        val subtype = imi.getSubtypeAt(0)
        assertThat(subtype.mode, equalTo("keyboard"))
        assertThat(subtype.isAsciiCapable, equalTo(true))
        assertThat(imi.settingsActivity, equalTo(SettingsActivity::class.java.name))

        val pm = context.packageManager
        assertThat(pm.getLaunchIntentForPackage(context.packageName), nullValue())
        val launcherMatches = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setPackage(context.packageName),
            PackageManager.ResolveInfoFlags.of(0L),
        )
        assertThat(launcherMatches.size, equalTo(0))

        val settingsComponent = ComponentName(imi.packageName, imi.settingsActivity)
        val settingsInfo = pm.getActivityInfo(
            settingsComponent,
            PackageManager.ComponentInfoFlags.of(0L),
        )
        assertThat(settingsInfo.exported, equalTo(true))
        assertThat(settingsInfo.directBootAware, equalTo(true))

        // Launch SettingsActivity cleanly via the IME settingsActivity component.
        val settingsIntent = Intent().setComponent(settingsComponent)
        ActivityScenario.launch<SettingsActivity>(settingsIntent).use { scenario ->
            scenario.onActivity { activity ->
                assertThat(activity.isFinishing, equalTo(false))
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
                assertThat(view.isSecondaryPanelShowing(), equalTo(true))
                val panelRect = Rect()
                assertThat(view.copySecondaryPanelRect(panelRect), equalTo(true))
                assertTrue(
                    "Expected popup above row 0 key ($panelRect vs top=$qVisualTop)",
                    panelRect.top >= 0 && panelRect.bottom < qVisualTop
                )
                assertThat(view.openPanelSelectedIndex, equalTo(0))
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
                assertThat(committed, equalTo(listOf("1")))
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
                assertThat(view.isSecondaryPanelShowing(), equalTo(true))
                assertThat(view.openPanelSelectedIndex, equalTo(0))
                val panelRect = Rect()
                assertThat(view.copySecondaryPanelRect(panelRect), equalTo(true))
                assertTrue(panelRect.bottom < periodVisualTop)
                val sec0Rect = Rect()
                assertThat(view.copySecondaryCellRect(0, sec0Rect), equalTo(true))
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
                assertThat(committed, equalTo(listOf("?")))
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
                assertThat(view.isKeyPreviewShowing(), equalTo(true))
                assertThat(view.activePreviewKeyIndex, equalTo(0))
                val previewRect = Rect()
                assertThat(view.copyKeyPreviewRect(previewRect), equalTo(true))
                assertTrue(previewRect.top >= 0 && previewRect.top < geom.visualTop(0))
                assertTrue(previewRect.right <= view.width && previewRect.bottom <= view.height)
                assertTrue(previewRect.width() * 3 <= previewRect.height() * 2)
                assertThat(view.height, equalTo(initialHeight))
                assertThat(view.currentGeometry.interactiveTop, equalTo(initialInteractiveTop))

                // Moving to an adjacent key ('w') updates the preview immediately.
                val wx = (geom.visualLeft(1) + geom.visualRight(1)) * 0.5f
                val wy = (geom.visualTop(1) + geom.visualBottom(1)) * 0.5f
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        t0,
                        t0 + 10,
                        MotionEvent.ACTION_MOVE,
                        wx,
                        wy,
                        0
                    )
                )
                assertThat(view.isKeyPreviewShowing(), equalTo(true))
                assertThat(view.activePreviewKeyIndex, equalTo(1))

                // Release dismisses preview immediately.
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        t0,
                        t0 + 20,
                        MotionEvent.ACTION_UP,
                        wx,
                        wy,
                        0
                    )
                )
                assertThat(committed, equalTo(listOf("w")))
                assertThat(view.isKeyPreviewShowing(), equalTo(false))
                assertThat(view.activePreviewKeyIndex, equalTo(-1))

                // 2. Functional keys & spacebar show no preview.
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
                    assertThat(
                        "No preview expected for kind $kind",
                        view.isKeyPreviewShowing(),
                        equalTo(false),
                    )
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
                    assertThat(view.isKeyPreviewShowing(), equalTo(false))
                }

                // 3. Long press on 'q' switches cleanly from preview to secondary panel.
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
                assertThat(view.isKeyPreviewShowing(), equalTo(true))
            }

            SystemClock.sleep(430L)
            instrumentation.waitForIdleSync()

            scenario.onActivity {
                assertThat(view.isSecondaryPanelShowing(), equalTo(true))
                assertThat(
                    "Preview must hide when secondary panel opens",
                    view.isKeyPreviewShowing(),
                    equalTo(false),
                )
                assertThat(view.height, equalTo(initialHeight))
                assertThat(view.currentGeometry.interactiveTop, equalTo(initialInteractiveTop))
                view.resetInteraction()
                assertThat(view.isSecondaryPanelShowing(), equalTo(false))
                assertThat(view.isKeyPreviewShowing(), equalTo(false))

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
                assertThat(view.activePreviewKeyIndex, equalTo(0))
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
                assertThat(view.activePreviewKeyIndex, equalTo(1))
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
                assertThat(view.activePreviewKeyIndex, equalTo(1))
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
                assertThat(committed, equalTo(listOf("q", "w")))
                assertThat(view.isKeyPreviewShowing(), equalTo(false))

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
                assertThat(view.isKeyPreviewShowing(), equalTo(true))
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
                assertThat(view.isKeyPreviewShowing(), equalTo(false))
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
                assertThat(view.isKeyPreviewShowing(), equalTo(false))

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
                assertThat(view.isKeyPreviewShowing(), equalTo(true))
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
                assertThat(view.isKeyPreviewShowing(), equalTo(false))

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
                assertThat(view.isKeyPreviewShowing(), equalTo(true))
                view.resetInteraction()
                assertThat(view.isKeyPreviewShowing(), equalTo(false))

                // 6. Wide keys (landscape) cap preview width to 1:1.5 (height * 2 / 3) with edge clamping.
                val landState = KeyboardState().apply {
                    onStartInput(EditorFieldSpec.DEFAULT, SubtypeId.EN_US)
                }
                val landConfig = Config()
                val landRef = ReferenceMetrics(2200, 1080, isLandscape = true)
                view.bindState(landState, landConfig, landRef, generation = 2)
                val landH = computeDesiredKeyboardHeightPx(landRef, landConfig, 1080) +
                        (120 * view.resources.displayMetrics.density).toInt()
                view.measure(
                    MeasureSpec.makeMeasureSpec(2200, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(landH, MeasureSpec.AT_MOST),
                )
                view.layout(0, 0, view.measuredWidth, view.measuredHeight)
                val landGeom = view.currentGeometry
                val landKeyW = landGeom.visualRight(0) - landGeom.visualLeft(0)
                val lqx = (landGeom.visualLeft(0) + landGeom.visualRight(0)) * 0.5f
                val lqy = (landGeom.visualTop(0) + landGeom.visualBottom(0)) * 0.5f
                val tl2 = SystemClock.uptimeMillis()
                view.dispatchTouchEvent(
                    MotionEvent.obtain(tl2, tl2, MotionEvent.ACTION_DOWN, lqx, lqy, 0)
                )
                val landPreviewRect = Rect()
                assertThat(view.copyKeyPreviewRect(landPreviewRect), equalTo(true))
                assertThat(landPreviewRect.width(), equalTo((landPreviewRect.height() * 2) / 3))
                assertTrue(landPreviewRect.width() < landKeyW)
                assertTrue(landPreviewRect.left >= 0 && landPreviewRect.right <= view.width)
                assertTrue(landPreviewRect.top >= 0 && landPreviewRect.bottom <= view.height)
                view.resetInteraction()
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
                assertThat(view.isKeyPreviewShowing(), equalTo(false))
                view.dispatchTouchEvent(
                    MotionEvent.obtain(ts, ts + 20, MotionEvent.ACTION_UP, sx, sy, 0)
                )
                assertThat(commits.removeAt(commits.lastIndex), equalTo(","))
            }
        }
    }

    @Test
    fun nonAlphabetLayoutsDisableKeyPreviewsWhilePreservingLongPressSecondaries() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            lateinit var view: KeyboardView
            val commits = ArrayList<String>()
            val state = KeyboardState()
            val ref = ReferenceMetrics(1080, 2400, isLandscape = false)
            val config = Config()

            scenario.onActivity { activity ->
                val hostFixture = ImeTestHostFixture(activity)
                view = KeyboardView(activity)
                view.actionListener = object : KeyboardActionListener {
                    override fun onCommitText(text: String, keyKind: Byte) {
                        commits.add(text)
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
                hostFixture.keyboardSlot.addView(view)
                val h = computeDesiredKeyboardHeightPx(ref, config, 2400) +
                        (120 * view.resources.displayMetrics.density).toInt()

                fun bindAndLayout(gen: Int) {
                    view.bindState(state, config, ref, generation = gen)
                    view.measure(
                        MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(h, MeasureSpec.AT_MOST),
                    )
                    view.layout(0, 0, view.measuredWidth, view.measuredHeight)
                }

                // 1. Symbols base & shifted disable key-press previews while still committing.
                state.onStartInput(EditorFieldSpec.DEFAULT, SubtypeId.EN_US)
                state.onToggleSymbols()
                bindAndLayout(1)
                val symBaseGeom = view.currentGeometry
                val s0x = (symBaseGeom.visualLeft(0) + symBaseGeom.visualRight(0)) * 0.5f
                val s0y = (symBaseGeom.visualTop(0) + symBaseGeom.visualBottom(0)) * 0.5f
                val t0 = SystemClock.uptimeMillis()
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        t0,
                        t0,
                        MotionEvent.ACTION_DOWN,
                        s0x,
                        s0y,
                        0
                    )
                )
                assertThat(view.isKeyPreviewShowing(), equalTo(false))
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        t0,
                        t0 + 20,
                        MotionEvent.ACTION_UP,
                        s0x,
                        s0y,
                        0
                    )
                )
                assertThat(commits.removeAt(commits.lastIndex), equalTo("1"))

                state.onShiftTapped(t0 + 30)
                bindAndLayout(2)
                val symShiftGeom = view.currentGeometry
                val ssx = (symShiftGeom.visualLeft(0) + symShiftGeom.visualRight(0)) * 0.5f
                val ssy = (symShiftGeom.visualTop(0) + symShiftGeom.visualBottom(0)) * 0.5f
                val t1 = SystemClock.uptimeMillis()
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        t1,
                        t1,
                        MotionEvent.ACTION_DOWN,
                        ssx,
                        ssy,
                        0
                    )
                )
                assertThat(view.isKeyPreviewShowing(), equalTo(false))
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        t1,
                        t1 + 20,
                        MotionEvent.ACTION_UP,
                        ssx,
                        ssy,
                        0
                    )
                )
                assertThat(commits.removeAt(commits.lastIndex), equalTo("~"))

                // 2. Numeric phone disables key-press previews, yet preserves long-press secondary '+' on '0'.
                val phoneSpec = EditorFieldSpec.fromRaw(
                    inputType = android.text.InputType.TYPE_CLASS_PHONE,
                    imeOptions = EditorInfo.IME_ACTION_DONE,
                    actionId = 0,
                    hasActionLabel = false,
                )
                state.onStartInput(phoneSpec, SubtypeId.EN_US)
                bindAndLayout(3)
                val phoneLayout = view.currentLayoutSpec
                val zeroIdx =
                    (0 until phoneLayout.keyCount).single { phoneLayout.primaryOutput(it) == "0" }
                val phoneGeom = view.currentGeometry
                val zx = (phoneGeom.visualLeft(zeroIdx) + phoneGeom.visualRight(zeroIdx)) * 0.5f
                val zy = (phoneGeom.visualTop(zeroIdx) + phoneGeom.visualBottom(zeroIdx)) * 0.5f
                val t2 = SystemClock.uptimeMillis()
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        t2,
                        t2,
                        MotionEvent.ACTION_DOWN,
                        zx,
                        zy,
                        0
                    )
                )
                assertThat(view.isKeyPreviewShowing(), equalTo(false))
            }

            SystemClock.sleep(430L)
            instrumentation.waitForIdleSync()

            scenario.onActivity {
                assertThat(view.isKeyPreviewShowing(), equalTo(false))
                assertThat(view.isSecondaryPanelShowing(), equalTo(true))
                val phoneLayout = view.currentLayoutSpec
                val zeroIdx =
                    (0 until phoneLayout.keyCount).single { phoneLayout.primaryOutput(it) == "0" }
                val phoneGeom = view.currentGeometry
                val zx = (phoneGeom.visualLeft(zeroIdx) + phoneGeom.visualRight(zeroIdx)) * 0.5f
                val zy = (phoneGeom.visualTop(zeroIdx) + phoneGeom.visualBottom(zeroIdx)) * 0.5f
                val t3 = SystemClock.uptimeMillis()
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        t3,
                        t3 + 10,
                        MotionEvent.ACTION_UP,
                        zx,
                        zy,
                        0
                    )
                )
                assertThat(view.isSecondaryPanelShowing(), equalTo(false))
                assertThat(commits.removeAt(commits.lastIndex), equalTo("+"))
            }
        }
    }

    @Test
    fun keyboardImeServiceInsetsConfigReloadAndLanguagePersistence() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            lateinit var host: ImeTestHostFixture
            scenario.onActivity { activity ->
                host = ImeTestHostFixture(activity)
            }
            instrumentation.waitForIdleSync()

            scenario.onActivity { activity ->
                val store = ConfigStore(activity)
                val savedConfig = store.load()
                val savedLang = store.loadActiveLanguage(SubtypeId.EN_US)

                val info = EditorInfo()
                val editIc = host.singleLineEdit.onCreateInputConnection(info)
                info.inputType =
                    android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI

                val service = object : KeyboardImeService() {
                    fun attachForTest(base: Context) {
                        attachBaseContext(base)
                    }

                    override fun getCurrentInputConnection() = editIc
                }

                try {
                    store.save(Config(showNumberRow = false))
                    store.saveActiveLanguage(SubtypeId.EN_US)

                    service.attachForTest(activity)
                    service.onCreate()
                    val view = service.onCreateInputView() as KeyboardView
                    host.keyboardSlot.addView(view)

                    // Update ConfigStore before onStartInputView to verify reload.
                    store.save(Config(showNumberRow = true))
                    service.onStartInput(info, restarting = false)
                    service.onStartInputView(info, restarting = false)

                    val h = computeDesiredKeyboardHeightPx(
                        ReferenceMetrics(1080, 2400, isLandscape = false),
                        Config(showNumberRow = true),
                        2400,
                    ) + (120 * view.resources.displayMetrics.density).toInt()
                    view.measure(
                        MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(h, MeasureSpec.AT_MOST),
                    )
                    view.layout(0, 0, view.measuredWidth, view.measuredHeight)

                    // Config reload & URI contextual punctuation applied.
                    assertThat(view.currentLayoutSpec, equalTo(Layouts.EN_BASE_NUM))
                    assertThat(view.currentContextualPunctuation, equalTo("/"))

                    // onComputeInsets without panel: touchableRegion covers keyboard body only.
                    val winLoc = IntArray(2)
                    view.getLocationInWindow(winLoc)
                    val interactive = Rect()
                    view.copyInteractiveBounds(interactive)
                    val expectedTop = winLoc[1] + interactive.top

                    val baseInsets = android.inputmethodservice.InputMethodService.Insets()
                    service.onComputeInsets(baseInsets)
                    assertThat(baseInsets.contentTopInsets, equalTo(expectedTop))
                    assertThat(baseInsets.visibleTopInsets, equalTo(expectedTop))
                    assertThat(
                        baseInsets.touchableInsets,
                        equalTo(android.inputmethodservice.InputMethodService.Insets.TOUCHABLE_INSETS_REGION),
                    )
                    assertThat(
                        baseInsets.touchableRegion.bounds,
                        equalTo(
                            Rect(
                                winLoc[0],
                                expectedTop,
                                winLoc[0] + view.width,
                                winLoc[1] + view.height
                            )
                        ),
                    )

                    // Open a secondary panel on a key with secondaries and verify touchableRegion unions it
                    // without shifting contentTopInsets/visibleTopInsets.
                    val anchorIdx = (0 until view.currentLayoutSpec.keyCount).first {
                        view.currentLayoutSpec.secondaryCount(it) > 0
                    }
                    assertThat(view.openSecondaryPanelForAccessibility(anchorIdx), equalTo(true))
                    val panelRect = Rect()
                    assertThat(view.copySecondaryPanelRect(panelRect), equalTo(true))
                    val panelInsets = android.inputmethodservice.InputMethodService.Insets()
                    service.onComputeInsets(panelInsets)
                    assertThat(panelInsets.contentTopInsets, equalTo(expectedTop))
                    assertThat(panelInsets.visibleTopInsets, equalTo(expectedTop))
                    assertThat(
                        panelInsets.touchableRegion.contains(
                            winLoc[0] + panelRect.centerX(),
                            winLoc[1] + panelRect.centerY(),
                        ),
                        equalTo(true),
                    )
                    view.closeSecondaryPanelForAccessibility()

                    // Language toggle persists to ConfigStore and updates the bound layout.
                    service.onToggleLanguage()
                    assertThat(store.loadActiveLanguage(SubtypeId.EN_US), equalTo(SubtypeId.TH_TH))
                    assertThat(view.currentLayoutSpec, equalTo(Layouts.TH_BASE_NUM))

                    // Committing text routes through EditorSession into the real EditText.
                    service.onCommitText("/", LayoutSpec.KEY_TEXT)
                    assertThat(host.singleLineEdit.text.toString(), equalTo("/"))

                    // Icon-backed Shift lock and Enter action changes reuse FittedLabels without re-measuring.
                    service.onToggleLanguage() // back to EN_US
                    service.onShiftTap() // OFF -> ONE_SHOT (EN_SHIFT_NUM)
                    val oneShotLabels = view.currentFittedLabels
                    service.onShiftTap() // ONE_SHOT -> LOCKED (same EN_SHIFT_NUM, icon-backed)
                    assertThat(view.currentFittedLabels === oneShotLabels, equalTo(true))

                    val nextInfo = EditorInfo().apply {
                        inputType = android.text.InputType.TYPE_CLASS_TEXT
                        imeOptions = EditorInfo.IME_ACTION_NEXT
                    }
                    service.onStartInput(nextInfo, restarting = false)
                    service.onStartInputView(nextInfo, restarting = false)
                    val nextLabels = view.currentFittedLabels
                    val doneInfo = EditorInfo().apply {
                        inputType = android.text.InputType.TYPE_CLASS_TEXT
                        imeOptions = EditorInfo.IME_ACTION_DONE
                    }
                    service.onStartInput(doneInfo, restarting = false)
                    service.onStartInputView(doneInfo, restarting = false)
                    assertThat(view.currentFittedLabels === nextLabels, equalTo(true))

                    service.onFinishInputView(true)
                    service.onFinishInput()
                    service.onDestroy()
                } finally {
                    store.save(savedConfig)
                    store.saveActiveLanguage(savedLang)
                }
            }
        }
    }
}
