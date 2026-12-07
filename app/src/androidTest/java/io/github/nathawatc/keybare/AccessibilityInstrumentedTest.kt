package io.github.nathawatc.keybare

import android.graphics.Rect
import android.view.View.MeasureSpec
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.view.accessibility.AccessibilityNodeProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AccessibilityInstrumentedTest {
    @Test
    fun primaryAndSecondaryNodesExposeBoundsActionsAndStaleIdGuards() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val hostFixture = ImeTestHostFixture(activity)
                val commits = ArrayList<String>()
                val state = KeyboardState().apply {
                    onStartInput(EditorFieldSpec.DEFAULT, SubtypeId.EN_US)
                }
                val ref = ReferenceMetrics(1080, 2400, isLandscape = false)
                val config = Config()

                val view = KeyboardView(activity)
                view.actionListener = object : KeyboardActionListener {
                    override fun onCommitText(text: String, keyKind: Byte) {
                        commits.add(text)
                    }

                    override fun onDelete(): Boolean = true
                    override fun onEnter() = Unit
                    override fun onShiftTap() {
                        state.onShiftTapped(100L)
                        view.applyStateChange(state, generation = 1)
                    }

                    override fun onToggleSymbols() = Unit
                    override fun onToggleLanguage() = Unit
                    override fun onTogglePhoneSymbols() = Unit
                    override fun onSpaceCursorStep(direction: Int): Boolean = false
                    override fun onSpaceCursorDragEnd() = Unit
                    override fun onDeleteSwipeStep(direction: Int): Boolean = false
                    override fun onDeleteSwipeEnd(commit: Boolean) = Unit
                }

                hostFixture.keyboardSlot.addView(view)
                view.bindState(state, config, ref, generation = 1)
                val h = computeDesiredKeyboardHeightPx(ref, config, 2400)
                view.measure(
                    MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(h, MeasureSpec.AT_MOST),
                )
                view.layout(0, 0, view.measuredWidth, view.measuredHeight)

                val provider = view.accessibilityNodeProvider as KeyboardAccessibilityProvider
                val host =
                    provider.createAccessibilityNodeInfo(AccessibilityNodeProvider.HOST_VIEW_ID)!!
                assertEquals(Layouts.EN_BASE.keyCount, host.childCount)

                val periodIdx =
                    (0 until Layouts.EN_BASE.keyCount).first { Layouts.EN_BASE.primaryOutput(it) == "." }
                val periodId = KeyboardAccessibilityProvider.encodePrimaryId(
                    view.currentLayoutEpoch,
                    periodIdx
                )
                val periodNode = provider.createAccessibilityNodeInfo(periodId)!!
                val periodBounds = Rect()
                periodNode.getBoundsInScreen(periodBounds)
                assertFalse(periodBounds.isEmpty)
                assertFalse(periodNode.contentDescription.isNullOrBlank())
                assertTrue(periodNode.actionList.contains(AccessibilityAction.ACTION_CLICK))
                assertTrue(periodNode.actionList.contains(AccessibilityAction.ACTION_LONG_CLICK))

                // Focus & clear-focus actions work.
                assertTrue(
                    provider.performAction(
                        periodId,
                        AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS,
                        null
                    )
                )
                assertTrue(provider.createAccessibilityNodeInfo(periodId)!!.isAccessibilityFocused)
                assertTrue(
                    provider.performAction(
                        periodId,
                        AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS,
                        null
                    )
                )
                assertFalse(provider.createAccessibilityNodeInfo(periodId)!!.isAccessibilityFocused)

                // Long click opens secondary panel without committing '.'.
                assertTrue(
                    provider.performAction(
                        periodId,
                        AccessibilityNodeInfo.ACTION_LONG_CLICK,
                        null
                    )
                )
                assertTrue(commits.isEmpty())
                assertTrue(view.isSecondaryPanelShowing())

                val hostWithPanel =
                    provider.createAccessibilityNodeInfo(AccessibilityNodeProvider.HOST_VIEW_ID)!!
                val expectedSecCount = Layouts.EN_BASE.secondaryCount(periodIdx)
                assertEquals(Layouts.EN_BASE.keyCount + expectedSecCount, hostWithPanel.childCount)

                // Every secondary node has bounds, label, and click action.
                for (j in 0 until expectedSecCount) {
                    val secId = KeyboardAccessibilityProvider.encodeSecondaryId(
                        view.currentLayoutEpoch,
                        periodIdx,
                        j,
                    )
                    val secNode = provider.createAccessibilityNodeInfo(secId)!!
                    val secBounds = Rect()
                    secNode.getBoundsInWindow(secBounds)
                    assertFalse(secBounds.isEmpty)
                    assertEquals(
                        Layouts.EN_BASE.secondaryOutput(periodIdx, j),
                        secNode.contentDescription.toString()
                    )
                    assertTrue(secNode.actionList.contains(AccessibilityAction.ACTION_CLICK))
                }

                // Dismiss closes panel without committing.
                assertTrue(
                    provider.performAction(
                        periodId,
                        AccessibilityNodeInfo.ACTION_DISMISS,
                        null
                    )
                )
                assertFalse(view.isSecondaryPanelShowing())
                assertTrue(commits.isEmpty())

                // Reopen secondary panel and click secondary item 1 ('!').
                assertTrue(
                    provider.performAction(
                        periodId,
                        AccessibilityNodeInfo.ACTION_LONG_CLICK,
                        null
                    )
                )
                val sec1Id = KeyboardAccessibilityProvider.encodeSecondaryId(
                    view.currentLayoutEpoch,
                    periodIdx,
                    1
                )
                assertTrue(provider.performAction(sec1Id, AccessibilityNodeInfo.ACTION_CLICK, null))
                assertEquals(listOf("!"), commits)
                assertFalse(view.isSecondaryPanelShowing())

                // Stale virtual ID after layoutEpoch change cannot read or dispatch.
                val oldEpoch = view.currentLayoutEpoch
                val oldQId = KeyboardAccessibilityProvider.encodePrimaryId(oldEpoch, 0)
                val shiftIdx =
                    (0 until Layouts.EN_BASE.keyCount).first { Layouts.EN_BASE.kind(it) == LayoutSpec.KEY_SHIFT }
                val shiftId = KeyboardAccessibilityProvider.encodePrimaryId(oldEpoch, shiftIdx)
                assertTrue(
                    provider.performAction(
                        shiftId,
                        AccessibilityNodeInfo.ACTION_CLICK,
                        null
                    )
                )
                assertTrue(view.currentLayoutEpoch > oldEpoch)
                assertNull(provider.createAccessibilityNodeInfo(oldQId))
                assertFalse(
                    provider.performAction(
                        oldQId,
                        AccessibilityNodeInfo.ACTION_CLICK,
                        null
                    )
                )

                // Thai subtype exposes ICU Thai character names without emitting editor text.
                state.onSubtypeChanged(SubtypeId.TH_TH)
                view.applyStateChange(state, generation = 2)
                val koKaiIdx =
                    (0 until Layouts.TH_BASE.keyCount).first { Layouts.TH_BASE.primaryOutput(it) == "\u0E01" }
                val koKaiId =
                    KeyboardAccessibilityProvider.encodePrimaryId(view.currentLayoutEpoch, koKaiIdx)
                val koKaiNode = provider.createAccessibilityNodeInfo(koKaiId)!!
                assertTrue(
                    koKaiNode.contentDescription.toString().contains("THAI", ignoreCase = true)
                )
            }
        }
    }
}
