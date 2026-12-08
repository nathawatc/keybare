package io.github.nathawatc.keybare

import android.content.Context
import android.content.res.Configuration

/** Resolved semantic color ints for the Canvas keyboard, derived from platform dynamic colors. */
data class KeyboardPalette(
    val background: Int,
    val keyFill: Int,
    val keyPressedFill: Int,
    val keyFunctionalFill: Int,
    val keyFunctionalPressedFill: Int,
    val keyActionFill: Int,
    val keyActionPressedFill: Int,
    val keyText: Int,
    val keyFunctionalContent: Int,
    val keyActionContent: Int,
    val keyShiftActiveContent: Int,
    val keyHintText: Int,
    val panelBackground: Int,
    val panelBorder: Int,
    val panelSelectedFill: Int,
    val panelText: Int,
    val panelSelectedText: Int,
    val previewBackground: Int,
    val previewBorder: Int,
    val previewText: Int,
)

/** Native `android.R.color.system_*` resource IDs for each semantic keyboard color slot. */
data class KeyboardColorResources(
    val background: Int,
    val keyFill: Int,
    val keyPressedFill: Int,
    val keyFunctionalFill: Int,
    val keyFunctionalPressedFill: Int,
    val keyActionFill: Int,
    val keyActionPressedFill: Int,
    val keyText: Int,
    val keyFunctionalContent: Int,
    val keyActionContent: Int,
    val keyShiftActiveContent: Int,
    val keyHintText: Int,
    val panelBackground: Int,
    val panelBorder: Int,
    val panelSelectedFill: Int,
    val panelText: Int,
    val panelSelectedText: Int,
    val previewBackground: Int,
    val previewBorder: Int,
    val previewText: Int,
)

/** Lightweight semantic mapping from keyboard roles to Android dynamic system color resources. */
object KeyboardTheme {
    private val LIGHT_RESOURCES = KeyboardColorResources(
        background = android.R.color.system_surface_container_light,
        keyFill = android.R.color.system_surface_container_lowest_light,
        keyPressedFill = android.R.color.system_surface_container_highest_light,
        keyFunctionalFill = android.R.color.system_secondary_container_light,
        keyFunctionalPressedFill = android.R.color.system_accent2_200,
        keyActionFill = android.R.color.system_primary_light,
        keyActionPressedFill = android.R.color.system_accent1_700,
        keyText = android.R.color.system_on_surface_light,
        keyFunctionalContent = android.R.color.system_on_secondary_container_light,
        keyActionContent = android.R.color.system_on_primary_light,
        keyShiftActiveContent = android.R.color.system_primary_light,
        keyHintText = android.R.color.system_on_surface_variant_light,
        panelBackground = android.R.color.system_surface_container_high_light,
        panelBorder = android.R.color.system_outline_variant_light,
        panelSelectedFill = android.R.color.system_primary_light,
        panelText = android.R.color.system_on_surface_light,
        panelSelectedText = android.R.color.system_on_primary_light,
        previewBackground = android.R.color.system_surface_container_highest_light,
        previewBorder = android.R.color.system_outline_variant_light,
        previewText = android.R.color.system_on_surface_light,
    )

    private val DARK_RESOURCES = KeyboardColorResources(
        background = android.R.color.system_surface_container_low_dark,
        keyFill = android.R.color.system_surface_container_high_dark,
        keyPressedFill = android.R.color.system_surface_bright_dark,
        keyFunctionalFill = android.R.color.system_secondary_container_dark,
        keyFunctionalPressedFill = android.R.color.system_accent2_600,
        keyActionFill = android.R.color.system_primary_dark,
        keyActionPressedFill = android.R.color.system_accent1_300,
        keyText = android.R.color.system_on_surface_dark,
        keyFunctionalContent = android.R.color.system_on_secondary_container_dark,
        keyActionContent = android.R.color.system_on_primary_dark,
        keyShiftActiveContent = android.R.color.system_primary_dark,
        keyHintText = android.R.color.system_on_surface_variant_dark,
        panelBackground = android.R.color.system_surface_bright_dark,
        panelBorder = android.R.color.system_outline_variant_dark,
        panelSelectedFill = android.R.color.system_primary_dark,
        panelText = android.R.color.system_on_surface_dark,
        panelSelectedText = android.R.color.system_on_primary_dark,
        previewBackground = android.R.color.system_surface_bright_dark,
        previewBorder = android.R.color.system_outline_variant_dark,
        previewText = android.R.color.system_on_surface_dark,
    )

    fun isSystemNightMode(configuration: Configuration): Boolean =
        (configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    fun colorResources(isSystemNight: Boolean): KeyboardColorResources =
        if (isSystemNight) DARK_RESOURCES else LIGHT_RESOURCES

    fun resolvePalette(
        context: Context,
        isSystemNight: Boolean = isSystemNightMode(context.resources.configuration),
    ): KeyboardPalette = resolvePalette(isSystemNight) { context.getColor(it) }

    internal inline fun resolvePalette(
        isSystemNight: Boolean,
        colorResolver: (Int) -> Int,
    ): KeyboardPalette {
        val res = colorResources(isSystemNight)
        return KeyboardPalette(
            background = colorResolver(res.background),
            keyFill = colorResolver(res.keyFill),
            keyPressedFill = colorResolver(res.keyPressedFill),
            keyFunctionalFill = colorResolver(res.keyFunctionalFill),
            keyFunctionalPressedFill = colorResolver(res.keyFunctionalPressedFill),
            keyActionFill = colorResolver(res.keyActionFill),
            keyActionPressedFill = colorResolver(res.keyActionPressedFill),
            keyText = colorResolver(res.keyText),
            keyFunctionalContent = colorResolver(res.keyFunctionalContent),
            keyActionContent = colorResolver(res.keyActionContent),
            keyShiftActiveContent = colorResolver(res.keyShiftActiveContent),
            keyHintText = colorResolver(res.keyHintText),
            panelBackground = colorResolver(res.panelBackground),
            panelBorder = colorResolver(res.panelBorder),
            panelSelectedFill = colorResolver(res.panelSelectedFill),
            panelText = colorResolver(res.panelText),
            panelSelectedText = colorResolver(res.panelSelectedText),
            previewBackground = colorResolver(res.previewBackground),
            previewBorder = colorResolver(res.previewBorder),
            previewText = colorResolver(res.previewText),
        )
    }
}
