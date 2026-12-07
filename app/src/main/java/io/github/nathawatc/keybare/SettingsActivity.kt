package io.github.nathawatc.keybare

import android.app.Activity
import android.os.Bundle
import android.widget.TextView

/** Native settings activity for Keybare appearance configuration. */
class SettingsActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply { text = getString(R.string.settings_title) })
    }
}
