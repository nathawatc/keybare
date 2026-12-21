package io.github.nathawatc.keybare

import android.graphics.Rect
import android.view.View.MeasureSpec
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.view.accessibility.AccessibilityNodeProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.CoreMatchers.hasItem
import org.hamcrest.CoreMatchers.nullValue
import org.hamcrest.MatcherAssert.assertThat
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
                    override fun onPaste() = Unit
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
                assertThat(host.childCount, equalTo(Layouts.EN_BASE.keyCount))

                val periodIdx =
                    (0 until Layouts.EN_BASE.keyCount).first { Layouts.EN_BASE.primaryOutput(it) == "." }
                val periodId = KeyboardAccessibilityProvider.encodePrimaryId(
                    view.currentLayoutEpoch,
                    periodIdx
                )
                val periodNode = provider.createAccessibilityNodeInfo(periodId)!!
                val periodBounds = Rect()
                periodNode.getBoundsInScreen(periodBounds)
                assertThat(periodBounds.isEmpty, equalTo(false))
                assertThat(periodNode.contentDescription.isNullOrBlank(), equalTo(false))
                assertThat(periodNode.actionList, hasItem(AccessibilityAction.ACTION_CLICK))
                assertThat(periodNode.actionList, hasItem(AccessibilityAction.ACTION_LONG_CLICK))

                // Focus & clear-focus actions work.
                assertThat(
                    provider.performAction(
                        periodId,
                        AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS,
                        null
                    ),
                    equalTo(true),
                )
                assertThat(
                    provider.createAccessibilityNodeInfo(periodId)!!.isAccessibilityFocused,
                    equalTo(true),
                )
                assertThat(
                    provider.performAction(
                        periodId,
                        AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS,
                        null
                    ),
                    equalTo(true),
                )
                assertThat(
                    provider.createAccessibilityNodeInfo(periodId)!!.isAccessibilityFocused,
                    equalTo(false),
                )

                // Long click opens secondary panel without committing '.'.
                assertThat(
                    provider.performAction(
                        periodId,
                        AccessibilityNodeInfo.ACTION_LONG_CLICK,
                        null
                    ),
                    equalTo(true),
                )
                assertThat(commits.isEmpty(), equalTo(true))
                assertThat(view.isSecondaryPanelShowing(), equalTo(true))

                val hostWithPanel =
                    provider.createAccessibilityNodeInfo(AccessibilityNodeProvider.HOST_VIEW_ID)!!
                val expectedSecCount = Layouts.EN_BASE.secondaryCount(periodIdx)
                assertThat(
                    hostWithPanel.childCount,
                    equalTo(Layouts.EN_BASE.keyCount + expectedSecCount),
                )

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
                    assertThat(secBounds.isEmpty, equalTo(false))
                    assertThat(
                        secNode.contentDescription.toString(),
                        equalTo(Layouts.EN_BASE.secondaryOutput(periodIdx, j)),
                    )
                    assertThat(secNode.actionList, hasItem(AccessibilityAction.ACTION_CLICK))
                }

                // Dismiss closes panel without committing.
                assertThat(
                    provider.performAction(
                        periodId,
                        AccessibilityNodeInfo.ACTION_DISMISS,
                        null
                    ),
                    equalTo(true),
                )
                assertThat(view.isSecondaryPanelShowing(), equalTo(false))
                assertThat(commits.isEmpty(), equalTo(true))

                // Reopen secondary panel and click secondary item 1 ('!').
                assertThat(
                    provider.performAction(
                        periodId,
                        AccessibilityNodeInfo.ACTION_LONG_CLICK,
                        null
                    ),
                    equalTo(true),
                )
                val sec1Id = KeyboardAccessibilityProvider.encodeSecondaryId(
                    view.currentLayoutEpoch,
                    periodIdx,
                    1
                )
                assertThat(
                    provider.performAction(sec1Id, AccessibilityNodeInfo.ACTION_CLICK, null),
                    equalTo(true),
                )
                assertThat(commits, equalTo(listOf("!")))
                assertThat(view.isSecondaryPanelShowing(), equalTo(false))

                // Stale virtual ID after layoutEpoch change cannot read or dispatch.
                val oldEpoch = view.currentLayoutEpoch
                val oldQId = KeyboardAccessibilityProvider.encodePrimaryId(oldEpoch, 0)
                val shiftIdx =
                    (0 until Layouts.EN_BASE.keyCount).first { Layouts.EN_BASE.kind(it) == LayoutSpec.KEY_SHIFT }
                val shiftId = KeyboardAccessibilityProvider.encodePrimaryId(oldEpoch, shiftIdx)
                assertThat(
                    provider.performAction(
                        shiftId,
                        AccessibilityNodeInfo.ACTION_CLICK,
                        null
                    ),
                    equalTo(true),
                )
                assertTrue(view.currentLayoutEpoch > oldEpoch)
                assertThat(provider.createAccessibilityNodeInfo(oldQId), nullValue())
                assertThat(
                    provider.performAction(
                        oldQId,
                        AccessibilityNodeInfo.ACTION_CLICK,
                        null
                    ),
                    equalTo(false),
                )

                // Thai subtype exposes ICU Thai character names without emitting editor text.
                state.onSubtypeChanged(SubtypeId.TH_TH)
                view.applyStateChange(state, generation = 2)
                val koKaiIdx =
                    (0 until Layouts.TH_BASE.keyCount).first { Layouts.TH_BASE.primaryOutput(it) == "\u0E01" }
                val koKaiId =
                    KeyboardAccessibilityProvider.encodePrimaryId(view.currentLayoutEpoch, koKaiIdx)
                val koKaiNode = provider.createAccessibilityNodeInfo(koKaiId)!!
                assertThat(
                    koKaiNode.contentDescription.toString().contains("THAI", ignoreCase = true),
                    equalTo(true),
                )
            }
        }
    }
}
