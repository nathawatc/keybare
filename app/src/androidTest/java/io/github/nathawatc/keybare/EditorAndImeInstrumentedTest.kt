package io.github.nathawatc.keybare

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.text.Selection
import android.view.KeyEvent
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

    @Test
    fun performPasteDelegatesContextMenuPasteToPlatformInputConnection() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val host = ImeTestHostFixture(activity)
                val info = EditorInfo()
                val realIc = host.singleLineEdit.onCreateInputConnection(info)
                assertThat(realIc != null, equalTo(true))
                val contextMenuIds = ArrayList<Int>()
                val wrappedIc = object : InputConnectionWrapper(realIc!!, false) {
                    override fun performContextMenuAction(id: Int): Boolean {
                        contextMenuIds.add(id)
                        return true
                    }
                }
                val session = EditorSession()
                val spec = EditorFieldSpec.fromEditorInfo(info)
                session.onStartInput(spec)
                session.onStartInputView(PlatformEditorConnection(wrappedIc), Locale.US, spec)

                assertThat(session.performPaste(), equalTo(EditorOutcome.ACCEPTED))
                assertThat(contextMenuIds, equalTo(listOf(android.R.id.paste)))
            }
        }
    }
}
