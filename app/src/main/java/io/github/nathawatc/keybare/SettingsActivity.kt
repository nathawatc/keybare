package io.github.nathawatc.keybare

import android.app.Activity
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

/**
 * Native programmatic settings activity for Keybare's seven appearance settings.
 * Persists directly to device-protected preferences without AndroidX or fragment dependencies.
 */
class SettingsActivity : Activity() {
    private lateinit var store: ConfigStore
    private lateinit var currentConfig: Config

    override fun onCreate(savedInstanceState: Bundle?) {
        store = ConfigStore(this)
        currentConfig = store.load()
        setTheme(
            when (currentConfig.themeMode) {
                ThemeMode.SYSTEM -> android.R.style.Theme_DeviceDefault_DayNight
                ThemeMode.LIGHT -> android.R.style.Theme_DeviceDefault_Light
                ThemeMode.DARK -> android.R.style.Theme_DeviceDefault
            },
        )
        super.onCreate(savedInstanceState)

        val density = resources.displayMetrics.density
        val basePad = (16f * density).toInt()
        val itemGap = (12f * density).toInt()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }

        val scrollView = ScrollView(this).apply {
            clipToPadding = false
            setPadding(basePad, basePad, basePad, basePad)
            addView(container)
            setOnApplyWindowInsetsListener { v, insets ->
                val bars = insets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
                )
                v.setPadding(
                    basePad + bars.left,
                    basePad + bars.top,
                    basePad + bars.right,
                    basePad + bars.bottom,
                )
                insets
            }
        }

        addPercentSlider(
            parent = container,
            title = getString(R.string.settings_height),
            min = Config.MIN_HEIGHT_PERCENT,
            max = Config.MAX_HEIGHT_PERCENT,
            initial = currentConfig.heightPercent,
            bottomMargin = itemGap,
        ) { value ->
            currentConfig = currentConfig.copy(heightPercent = value)
            store.save(currentConfig)
        }

        addPercentSlider(
            parent = container,
            title = getString(R.string.settings_font_scale),
            min = Config.MIN_FONT_SCALE_PERCENT,
            max = Config.MAX_FONT_SCALE_PERCENT,
            initial = currentConfig.fontScalePercent,
            bottomMargin = itemGap,
        ) { value ->
            currentConfig = currentConfig.copy(fontScalePercent = value)
            store.save(currentConfig)
        }

        addPercentSlider(
            parent = container,
            title = getString(R.string.settings_side_padding),
            min = Config.MIN_SIDE_PADDING_PERCENT,
            max = Config.MAX_SIDE_PADDING_PERCENT,
            initial = currentConfig.sidePaddingPercent,
            bottomMargin = itemGap,
        ) { value ->
            currentConfig = currentConfig.copy(sidePaddingPercent = value)
            store.save(currentConfig)
        }

        addPercentSlider(
            parent = container,
            title = getString(R.string.settings_portrait_bottom_padding),
            min = Config.MIN_PORTRAIT_BOTTOM_PADDING_PERCENT,
            max = Config.MAX_PORTRAIT_BOTTOM_PADDING_PERCENT,
            initial = currentConfig.portraitBottomPaddingPercent,
            bottomMargin = itemGap,
        ) { value ->
            currentConfig = currentConfig.copy(portraitBottomPaddingPercent = value)
            store.save(currentConfig)
        }

        addPercentSlider(
            parent = container,
            title = getString(R.string.settings_landscape_bottom_padding),
            min = Config.MIN_LANDSCAPE_BOTTOM_PADDING_PERCENT,
            max = Config.MAX_LANDSCAPE_BOTTOM_PADDING_PERCENT,
            initial = currentConfig.landscapeBottomPaddingPercent,
            bottomMargin = itemGap,
        ) { value ->
            currentConfig = currentConfig.copy(landscapeBottomPaddingPercent = value)
            store.save(currentConfig)
        }

        val numberRowSwitch = Switch(this).apply {
            text = getString(R.string.settings_show_number_row)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            isChecked = currentConfig.showNumberRow
            setOnCheckedChangeListener { _, isChecked ->
                if (isChecked != currentConfig.showNumberRow) {
                    currentConfig = currentConfig.copy(showNumberRow = isChecked)
                    store.save(currentConfig)
                }
            }
        }
        val switchParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            bottomMargin = itemGap
        }
        container.addView(numberRowSwitch, switchParams)

        val themeLabel = TextView(this).apply {
            text = getString(R.string.settings_theme)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        }
        container.addView(themeLabel)

        val systemId = View.generateViewId()
        val lightId = View.generateViewId()
        val darkId = View.generateViewId()

        val radioGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
            addView(
                RadioButton(context).apply {
                    id = systemId
                    text = getString(R.string.settings_theme_system)
                },
            )
            addView(
                RadioButton(context).apply {
                    id = lightId
                    text = getString(R.string.settings_theme_light)
                },
            )
            addView(
                RadioButton(context).apply {
                    id = darkId
                    text = getString(R.string.settings_theme_dark)
                },
            )
            check(
                when (currentConfig.themeMode) {
                    ThemeMode.SYSTEM -> systemId
                    ThemeMode.LIGHT -> lightId
                    ThemeMode.DARK -> darkId
                },
            )
            setOnCheckedChangeListener { _, checkedId ->
                val newTheme = when (checkedId) {
                    lightId -> ThemeMode.LIGHT
                    darkId -> ThemeMode.DARK
                    else -> ThemeMode.SYSTEM
                }
                if (newTheme != currentConfig.themeMode) {
                    currentConfig = currentConfig.copy(themeMode = newTheme)
                    store.save(currentConfig)
                    recreate()
                }
            }
        }
        val groupParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            bottomMargin = itemGap
        }
        container.addView(radioGroup, groupParams)

        val privacyText = TextView(this).apply {
            text = getString(R.string.settings_privacy_notice)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        }
        container.addView(privacyText)

        setContentView(scrollView)
        scrollView.requestApplyInsets()
    }

    private fun addPercentSlider(
        parent: LinearLayout,
        title: String,
        min: Int,
        max: Int,
        initial: Int,
        bottomMargin: Int,
        onValueChanged: (Int) -> Unit,
    ) {
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }

        val titleView = TextView(this).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val valueView = TextView(this).apply {
            text = getString(R.string.percent_format, initial)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        }

        headerRow.addView(titleView)
        headerRow.addView(valueView)
        parent.addView(headerRow)

        val seekBar = SeekBar(this).apply {
            this.min = min
            this.max = max
            progress = initial
            contentDescription = "$title $initial%"
            setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar, progress: Int, fromUser: Boolean) {
                        val clamped = progress.coerceIn(min, max)
                        val formatted = context.getString(R.string.percent_format, clamped)
                        valueView.text = formatted
                        sb.contentDescription = "$title $formatted"
                        if (fromUser) {
                            onValueChanged(clamped)
                        }
                    }

                    override fun onStartTrackingTouch(sb: SeekBar) = Unit

                    override fun onStopTrackingTouch(sb: SeekBar) = Unit
                },
            )
        }
        val sliderParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            this.bottomMargin = bottomMargin
        }
        parent.addView(seekBar, sliderParams)
    }
}
