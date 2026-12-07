package io.github.nathawatc.keybare

import android.app.Activity
import android.content.Context
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.SurroundingText
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout

/** Test-only view hierarchy mounted into [SettingsActivity] during instrumentation runs. */
class ImeTestHostFixture(activity: Activity) {
    val singleLineEdit: EditText
    val multilineEdit: EditText
    val passwordEdit: EditText
    val decimalSignedEdit: EditText
    val phoneEdit: EditText
    val datetimeEdit: EditText
    val failingEditorView: FailingEditorView
    val keyboardSlot: FrameLayout

    init {
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }

        singleLineEdit = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_DONE
            isSingleLine = true
        }
        multilineEdit = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            isSingleLine = false
        }
        passwordEdit = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            imeOptions = EditorInfo.IME_ACTION_DONE
        }
        decimalSignedEdit = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or
                    InputType.TYPE_NUMBER_FLAG_DECIMAL or
                    InputType.TYPE_NUMBER_FLAG_SIGNED
            imeOptions = EditorInfo.IME_ACTION_DONE
        }
        phoneEdit = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_PHONE
            imeOptions = EditorInfo.IME_ACTION_DONE
        }
        datetimeEdit = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_DATETIME
            imeOptions = EditorInfo.IME_ACTION_NEXT
        }
        failingEditorView = FailingEditorView(activity)
        keyboardSlot = FrameLayout(activity)

        root.addView(singleLineEdit)
        root.addView(multilineEdit)
        root.addView(passwordEdit)
        root.addView(decimalSignedEdit)
        root.addView(phoneEdit)
        root.addView(datetimeEdit)
        root.addView(
            failingEditorView,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 48)
        )
        root.addView(
            keyboardSlot,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ),
        )

        activity.setContentView(root)
    }

    class FailingEditorView(context: Context) : View(context) {
        var closeConnectionCount: Int = 0
            private set

        init {
            isFocusable = true
            isFocusableInTouchMode = true
        }

        override fun onCheckIsTextEditor(): Boolean = true

        override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
            outAttrs.inputType = InputType.TYPE_CLASS_TEXT
            outAttrs.imeOptions = EditorInfo.IME_ACTION_DONE
            return object : BaseInputConnection(this, true) {
                override fun getSurroundingText(
                    beforeLength: Int,
                    afterLength: Int,
                    flags: Int
                ): SurroundingText? = null

                override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean =
                    false

                override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean =
                    false

                override fun deleteSurroundingTextInCodePoints(
                    beforeLength: Int,
                    afterLength: Int
                ): Boolean = false

                override fun setSelection(start: Int, end: Int): Boolean = false
                override fun performEditorAction(editorAction: Int): Boolean = false
                override fun sendKeyEvent(event: KeyEvent?): Boolean = false
                override fun closeConnection() {
                    closeConnectionCount++
                    super.closeConnection()
                }
            }
        }
    }
}
