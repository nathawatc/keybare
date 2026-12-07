package io.github.nathawatc.keybare

/** High-contrast color palette for the Canvas keyboard view. */
data class KeyboardPalette(
    val background: Int,
    val keyFill: Int,
    val keyFunctionalFill: Int,
    val keyPressedFill: Int,
    val keyShiftActiveFill: Int,
    val keyShiftLockedFill: Int,
    val keyText: Int,
    val keyFunctionalText: Int,
    val keyShiftActiveText: Int,
    val keyHintText: Int,
    val panelBackground: Int,
    val panelBorder: Int,
    val panelSelectedFill: Int,
    val panelText: Int,
    val panelSelectedText: Int,
)

object KeyboardTheme {
    val LIGHT = KeyboardPalette(
        background = 0xFFECEFF1.toInt(),
        keyFill = 0xFFFFFFFF.toInt(),
        keyFunctionalFill = 0xFFD8DFE5.toInt(),
        keyPressedFill = 0xFFCFD8DC.toInt(),
        keyShiftActiveFill = 0xFF1A73E8.toInt(),
        keyShiftLockedFill = 0xFF0D47A1.toInt(),
        keyText = 0xFF1F1F1F.toInt(),
        keyFunctionalText = 0xFF1F1F1F.toInt(),
        keyShiftActiveText = 0xFFFFFFFF.toInt(),
        keyHintText = 0xFF5F6368.toInt(),
        panelBackground = 0xFFFFFFFF.toInt(),
        panelBorder = 0xFFB0BEC5.toInt(),
        panelSelectedFill = 0xFF1A73E8.toInt(),
        panelText = 0xFF1F1F1F.toInt(),
        panelSelectedText = 0xFFFFFFFF.toInt(),
    )

    val DARK = KeyboardPalette(
        background = 0xFF1B1C1E.toInt(),
        keyFill = 0xFF333538.toInt(),
        keyFunctionalFill = 0xFF27292C.toInt(),
        keyPressedFill = 0xFF4B4E52.toInt(),
        keyShiftActiveFill = 0xFF8AB4F8.toInt(),
        keyShiftLockedFill = 0xFF669DF6.toInt(),
        keyText = 0xFFE8EAED.toInt(),
        keyFunctionalText = 0xFFE8EAED.toInt(),
        keyShiftActiveText = 0xFF1B1C1E.toInt(),
        keyHintText = 0xFF9AA0A6.toInt(),
        panelBackground = 0xFF2D2F31.toInt(),
        panelBorder = 0xFF5F6368.toInt(),
        panelSelectedFill = 0xFF8AB4F8.toInt(),
        panelText = 0xFFE8EAED.toInt(),
        panelSelectedText = 0xFF1B1C1E.toInt(),
    )

    /** Resolves the effective palette from [themeMode] and the current system night flag. */
    fun resolvePalette(themeMode: ThemeMode, isSystemNight: Boolean): KeyboardPalette = when (themeMode) {
        ThemeMode.SYSTEM -> if (isSystemNight) DARK else LIGHT
        ThemeMode.LIGHT -> LIGHT
        ThemeMode.DARK -> DARK
    }
}
