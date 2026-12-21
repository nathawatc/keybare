package io.github.nathawatc.keybare

import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View.MeasureSpec
import android.view.inputmethod.EditorInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.MatcherAssert.assertThat
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class KeyboardPopupAndPreviewInstrumentedTest {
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
                    override fun onPaste() = Unit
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
                    override fun onPaste() = Unit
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
    fun symbolPagesEnableKeyPreviewsWhileSpecializedLayoutsDisableThemAndPreserveSecondaries() {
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
                    override fun onPaste() = Unit
                    override fun onTogglePhoneSymbols() = Unit
                    override fun onSpaceCursorStep(direction: Int): Boolean = false
                    override fun onSpaceCursorDragEnd() = Unit
                    override fun onDeleteSwipeStep(direction: Int): Boolean = false
                    override fun onDeleteSwipeEnd(commit: Boolean) = Unit
                }
                hostFixture.keyboardSlot.addView(view)
                val h = computeDesiredKeyboardHeightPx(ref, config, 2400) +
                        (120 * activity.resources.displayMetrics.density).toInt()

                fun bindAndLayout(gen: Int) {
                    view.bindState(state, config, ref, generation = gen)
                    view.measure(
                        MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(h, MeasureSpec.AT_MOST),
                    )
                    view.layout(0, 0, view.measuredWidth, view.measuredHeight)
                }

                // 1. Symbols base & shifted enable key-press previews on text keys and hide them on release/functional keys.
                state.onStartInput(EditorFieldSpec.DEFAULT, SubtypeId.EN_US)
                state.onToggleSymbols()
                bindAndLayout(1)
                val symBaseSpec = view.currentLayoutSpec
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
                assertThat(view.isKeyPreviewShowing(), equalTo(true))
                assertThat(view.activePreviewKeyIndex, equalTo(0))
                assertThat(view.activePreviewLabel, equalTo("1"))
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
                assertThat(view.isKeyPreviewShowing(), equalTo(false))
                assertThat(commits.removeAt(commits.lastIndex), equalTo("1"))

                val symDeleteIdx =
                    (0 until symBaseSpec.keyCount).first { symBaseSpec.kind(it) == LayoutSpec.KEY_DELETE }
                val sdx =
                    (symBaseGeom.visualLeft(symDeleteIdx) + symBaseGeom.visualRight(symDeleteIdx)) * 0.5f
                val sdy =
                    (symBaseGeom.visualTop(symDeleteIdx) + symBaseGeom.visualBottom(symDeleteIdx)) * 0.5f
                view.dispatchTouchEvent(
                    MotionEvent.obtain(t0 + 25, t0 + 25, MotionEvent.ACTION_DOWN, sdx, sdy, 0)
                )
                assertThat(view.isKeyPreviewShowing(), equalTo(false))
                view.dispatchTouchEvent(
                    MotionEvent.obtain(t0 + 25, t0 + 28, MotionEvent.ACTION_UP, sdx, sdy, 0)
                )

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
                assertThat(view.isKeyPreviewShowing(), equalTo(true))
                assertThat(view.activePreviewKeyIndex, equalTo(0))
                assertThat(view.activePreviewLabel, equalTo("~"))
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
                assertThat(view.isKeyPreviewShowing(), equalTo(false))
                assertThat(commits.removeAt(commits.lastIndex), equalTo("~"))

                // 2. Specialized numeric & decimal layouts disable key-press previews while still committing.
                val specializedCases = listOf(
                    android.text.InputType.TYPE_CLASS_NUMBER to "1",
                    (android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL) to ".",
                )
                var gen = 3
                for ((inputType, expectedChar) in specializedCases) {
                    val spec = EditorFieldSpec.fromRaw(
                        inputType = inputType,
                        imeOptions = EditorInfo.IME_ACTION_DONE,
                        actionId = 0,
                        hasActionLabel = false,
                    )
                    state.onStartInput(spec, SubtypeId.EN_US)
                    bindAndLayout(gen++)
                    val layout = view.currentLayoutSpec
                    val idx =
                        (0 until layout.keyCount).single { layout.primaryOutput(it) == expectedChar }
                    val geom = view.currentGeometry
                    val kx = (geom.visualLeft(idx) + geom.visualRight(idx)) * 0.5f
                    val ky = (geom.visualTop(idx) + geom.visualBottom(idx)) * 0.5f
                    val tn = SystemClock.uptimeMillis()
                    view.dispatchTouchEvent(
                        MotionEvent.obtain(tn, tn, MotionEvent.ACTION_DOWN, kx, ky, 0)
                    )
                    assertThat(view.isKeyPreviewShowing(), equalTo(false))
                    view.dispatchTouchEvent(
                        MotionEvent.obtain(tn, tn + 20, MotionEvent.ACTION_UP, kx, ky, 0)
                    )
                    assertThat(commits.removeAt(commits.lastIndex), equalTo(expectedChar))
                }

                // 3. Numeric phone disables key-press previews, yet preserves long-press secondary '+' on '0'.
                val phoneSpec = EditorFieldSpec.fromRaw(
                    inputType = android.text.InputType.TYPE_CLASS_PHONE,
                    imeOptions = EditorInfo.IME_ACTION_DONE,
                    actionId = 0,
                    hasActionLabel = false,
                )
                state.onStartInput(phoneSpec, SubtypeId.EN_US)
                bindAndLayout(gen)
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
    fun languageKeyTapLongPressPasteReleaseAndCancel() {
        var toggleLanguageCount = 0
        var pasteCount = 0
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
                    override fun onCommitText(text: String, keyKind: Byte) = Unit
                    override fun onDelete(): Boolean = false
                    override fun onEnter() = Unit
                    override fun onShiftTap() = Unit
                    override fun onToggleSymbols() = Unit
                    override fun onToggleLanguage() {
                        toggleLanguageCount++
                    }

                    override fun onPaste() {
                        pasteCount++
                    }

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
            var langIdx = -1
            var lx = 0f
            var ly = 0f
            var langVisualTop = 0

            // 1. Normal tap switches language without pasting.
            scenario.onActivity {
                val spec = view.currentLayoutSpec
                val geom = view.currentGeometry
                langIdx =
                    (0 until spec.keyCount).single { spec.kind(it) == LayoutSpec.KEY_LANGUAGE }
                langVisualTop = geom.visualTop(langIdx)
                lx = (geom.visualLeft(langIdx) + geom.visualRight(langIdx)) * 0.5f
                ly = (geom.visualTop(langIdx) + geom.visualBottom(langIdx)) * 0.5f
                val t0 = SystemClock.uptimeMillis()
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        t0,
                        t0,
                        MotionEvent.ACTION_DOWN,
                        lx,
                        ly,
                        0
                    )
                )
                assertThat(view.isKeyPreviewShowing(), equalTo(false))
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        t0,
                        t0 + 40,
                        MotionEvent.ACTION_UP,
                        lx,
                        ly,
                        0
                    )
                )
                assertThat(toggleLanguageCount, equalTo(1))
                assertThat(pasteCount, equalTo(0))
            }

            // 2. Long-press shows secondary popup with Paste node and release invokes Paste only.
            scenario.onActivity {
                val t1 = SystemClock.uptimeMillis()
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        t1,
                        t1,
                        MotionEvent.ACTION_DOWN,
                        lx,
                        ly,
                        0
                    )
                )
            }
            SystemClock.sleep(430L)
            instrumentation.waitForIdleSync()

            scenario.onActivity {
                assertThat(view.isSecondaryPanelShowing(), equalTo(true))
                assertThat(view.openPanelSelectedIndex, equalTo(0))
                assertThat(view.isKeyPreviewShowing(), equalTo(false))
                val panelRect = Rect()
                assertThat(view.copySecondaryPanelRect(panelRect), equalTo(true))
                assertTrue(
                    "Expected Paste popup above language key ($panelRect vs top=$langVisualTop)",
                    panelRect.bottom < langVisualTop,
                )
                // Verify accessibility exposes Paste on the open secondary popup node.
                val provider = view.accessibilityNodeProvider
                val pasteNodeId = KeyboardAccessibilityProvider.encodeSecondaryId(
                    view.currentLayoutEpoch,
                    langIdx,
                    0,
                )
                val pasteNode = provider.createAccessibilityNodeInfo(pasteNodeId)
                assertThat(pasteNode?.contentDescription?.toString(), equalTo("Paste"))

                val tUp = SystemClock.uptimeMillis()
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        tUp - 430L,
                        tUp,
                        MotionEvent.ACTION_UP,
                        lx,
                        ly,
                        0
                    )
                )
                assertThat(view.isSecondaryPanelShowing(), equalTo(false))
                assertThat(toggleLanguageCount, equalTo(1))
                assertThat(pasteCount, equalTo(1))
            }

            // 3. Long-press followed by ACTION_CANCEL triggers neither action.
            scenario.onActivity {
                val t2 = SystemClock.uptimeMillis()
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        t2,
                        t2,
                        MotionEvent.ACTION_DOWN,
                        lx,
                        ly,
                        0
                    )
                )
            }
            SystemClock.sleep(430L)
            instrumentation.waitForIdleSync()

            scenario.onActivity {
                assertThat(view.isSecondaryPanelShowing(), equalTo(true))
                val tCancel = SystemClock.uptimeMillis()
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        tCancel - 430L,
                        tCancel,
                        MotionEvent.ACTION_CANCEL,
                        lx,
                        ly,
                        0
                    )
                )
                assertThat(view.isSecondaryPanelShowing(), equalTo(false))
                assertThat(toggleLanguageCount, equalTo(1))
                assertThat(pasteCount, equalTo(1))
            }
        }
    }
}
