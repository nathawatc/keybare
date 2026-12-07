package io.github.nathawatc.keybare

import android.inputmethodservice.InputMethodService
import android.view.View

/** Entry-point input method service for Keybare. */
class KeyboardImeService : InputMethodService() {
    override fun onCreateInputView(): View = View(this)
}
