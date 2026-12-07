package io.github.nathawatc.keybare

/** Color theme preference for the keyboard and settings screen. */
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

/** Validated immutable appearance configuration loaded from device-protected storage. */
data class Config(
    val heightPercent: Int = DEFAULT_HEIGHT_PERCENT,
    val fontScalePercent: Int = DEFAULT_FONT_SCALE_PERCENT,
    val sidePaddingPercent: Int = DEFAULT_SIDE_PADDING_PERCENT,
    val portraitBottomPaddingPercent: Int = DEFAULT_PORTRAIT_BOTTOM_PADDING_PERCENT,
    val landscapeBottomPaddingPercent: Int = DEFAULT_LANDSCAPE_BOTTOM_PADDING_PERCENT,
    val themeMode: ThemeMode = DEFAULT_THEME_MODE,
    val showNumberRow: Boolean = DEFAULT_SHOW_NUMBER_ROW,
) {
    init {
        require(heightPercent in MIN_HEIGHT_PERCENT..MAX_HEIGHT_PERCENT)
        require(fontScalePercent in MIN_FONT_SCALE_PERCENT..MAX_FONT_SCALE_PERCENT)
        require(sidePaddingPercent in MIN_SIDE_PADDING_PERCENT..MAX_SIDE_PADDING_PERCENT)
        require(portraitBottomPaddingPercent in MIN_PORTRAIT_BOTTOM_PADDING_PERCENT..MAX_PORTRAIT_BOTTOM_PADDING_PERCENT)
        require(landscapeBottomPaddingPercent in MIN_LANDSCAPE_BOTTOM_PADDING_PERCENT..MAX_LANDSCAPE_BOTTOM_PADDING_PERCENT)
    }

    /** Returns the configured bottom padding percentage for the active orientation. */
    fun bottomPaddingPercent(isLandscape: Boolean): Int =
        if (isLandscape) landscapeBottomPaddingPercent else portraitBottomPaddingPercent

    companion object {
        const val MIN_HEIGHT_PERCENT = 20
        const val MAX_HEIGHT_PERCENT = 50
        const val DEFAULT_HEIGHT_PERCENT = 34

        const val MIN_FONT_SCALE_PERCENT = 50
        const val MAX_FONT_SCALE_PERCENT = 100
        const val DEFAULT_FONT_SCALE_PERCENT = 100

        const val MIN_SIDE_PADDING_PERCENT = 0
        const val MAX_SIDE_PADDING_PERCENT = 8
        const val DEFAULT_SIDE_PADDING_PERCENT = 1

        const val MIN_PORTRAIT_BOTTOM_PADDING_PERCENT = 0
        const val MAX_PORTRAIT_BOTTOM_PADDING_PERCENT = 8
        const val DEFAULT_PORTRAIT_BOTTOM_PADDING_PERCENT = 0

        const val MIN_LANDSCAPE_BOTTOM_PADDING_PERCENT = 0
        const val MAX_LANDSCAPE_BOTTOM_PADDING_PERCENT = 12
        const val DEFAULT_LANDSCAPE_BOTTOM_PADDING_PERCENT = 0

        val DEFAULT_THEME_MODE = ThemeMode.SYSTEM
        const val DEFAULT_SHOW_NUMBER_ROW = false

        /** Sanitizes persisted raw values, falling back to defaults for any out-of-range input. */
        fun fromRaw(
            heightPercent: Int,
            fontScalePercent: Int,
            sidePaddingPercent: Int,
            portraitBottomPaddingPercent: Int,
            landscapeBottomPaddingPercent: Int,
            themeName: String?,
            showNumberRow: Boolean = DEFAULT_SHOW_NUMBER_ROW,
        ): Config = Config(
            heightPercent = sanitize(heightPercent, MIN_HEIGHT_PERCENT, MAX_HEIGHT_PERCENT, DEFAULT_HEIGHT_PERCENT),
            fontScalePercent = sanitize(fontScalePercent, MIN_FONT_SCALE_PERCENT, MAX_FONT_SCALE_PERCENT, DEFAULT_FONT_SCALE_PERCENT),
            sidePaddingPercent = sanitize(sidePaddingPercent, MIN_SIDE_PADDING_PERCENT, MAX_SIDE_PADDING_PERCENT, DEFAULT_SIDE_PADDING_PERCENT),
            portraitBottomPaddingPercent = sanitize(
                portraitBottomPaddingPercent,
                MIN_PORTRAIT_BOTTOM_PADDING_PERCENT,
                MAX_PORTRAIT_BOTTOM_PADDING_PERCENT,
                DEFAULT_PORTRAIT_BOTTOM_PADDING_PERCENT,
            ),
            landscapeBottomPaddingPercent = sanitize(
                landscapeBottomPaddingPercent,
                MIN_LANDSCAPE_BOTTOM_PADDING_PERCENT,
                MAX_LANDSCAPE_BOTTOM_PADDING_PERCENT,
                DEFAULT_LANDSCAPE_BOTTOM_PADDING_PERCENT,
            ),
            themeMode = ThemeMode.entries.firstOrNull { it.name == themeName } ?: DEFAULT_THEME_MODE,
            showNumberRow = showNumberRow,
        )

        private fun sanitize(value: Int, min: Int, max: Int, default: Int): Int =
            if (value in min..max) value else default
    }
}
