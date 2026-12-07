package io.github.nathawatc.keybare

import android.content.Context
import android.content.SharedPreferences

/**
 * Persists the nine layout/gesture settings and the active language enum (`EN_US` / `TH_TH`)
 * in device-protected [SharedPreferences] so Direct Boot works before credential-protected
 * storage is unlocked. Never stores user text.
 */
class ConfigStore internal constructor(
    private val prefs: SharedPreferences,
) {
    constructor(context: Context) : this(
        context.createDeviceProtectedStorageContext()
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
    )

    fun load(): Config {
        val height = readInt(KEY_HEIGHT_PERCENT, Config.DEFAULT_HEIGHT_PERCENT)
        val fontScale = readInt(KEY_FONT_SCALE_PERCENT, Config.DEFAULT_FONT_SCALE_PERCENT)
        val sidePad = readInt(KEY_SIDE_PADDING_PERCENT, Config.DEFAULT_SIDE_PADDING_PERCENT)
        val portraitBottom = readInt(
            KEY_PORTRAIT_BOTTOM_PADDING_PERCENT,
            Config.DEFAULT_PORTRAIT_BOTTOM_PADDING_PERCENT,
        )
        val landscapeBottom = readInt(
            KEY_LANDSCAPE_BOTTOM_PADDING_PERCENT,
            Config.DEFAULT_LANDSCAPE_BOTTOM_PADDING_PERCENT,
        )
        val showNumberRow = readBoolean(KEY_SHOW_NUMBER_ROW, Config.DEFAULT_SHOW_NUMBER_ROW)
        val showSpecialChars =
            readBoolean(KEY_SHOW_SPECIAL_CHARS, Config.DEFAULT_SHOW_SPECIAL_CHARS)
        val spaceSwipeEnabled =
            readBoolean(KEY_SPACE_SWIPE_ENABLED, Config.DEFAULT_SPACE_SWIPE_ENABLED)
        val deleteSwipeEnabled =
            readBoolean(KEY_DELETE_SWIPE_ENABLED, Config.DEFAULT_DELETE_SWIPE_ENABLED)
        return Config.fromRaw(
            heightPercent = height,
            fontScalePercent = fontScale,
            sidePaddingPercent = sidePad,
            portraitBottomPaddingPercent = portraitBottom,
            landscapeBottomPaddingPercent = landscapeBottom,
            showNumberRow = showNumberRow,
            showSpecialChars = showSpecialChars,
            spaceSwipeEnabled = spaceSwipeEnabled,
            deleteSwipeEnabled = deleteSwipeEnabled,
        )
    }

    fun save(config: Config) {
        prefs.edit()
            .putInt(KEY_HEIGHT_PERCENT, config.heightPercent)
            .putInt(KEY_FONT_SCALE_PERCENT, config.fontScalePercent)
            .putInt(KEY_SIDE_PADDING_PERCENT, config.sidePaddingPercent)
            .putInt(KEY_PORTRAIT_BOTTOM_PADDING_PERCENT, config.portraitBottomPaddingPercent)
            .putInt(KEY_LANDSCAPE_BOTTOM_PADDING_PERCENT, config.landscapeBottomPaddingPercent)
            .putBoolean(KEY_SHOW_NUMBER_ROW, config.showNumberRow)
            .putBoolean(KEY_SHOW_SPECIAL_CHARS, config.showSpecialChars)
            .putBoolean(KEY_SPACE_SWIPE_ENABLED, config.spaceSwipeEnabled)
            .putBoolean(KEY_DELETE_SWIPE_ENABLED, config.deleteSwipeEnabled)
            .apply()
    }

    fun loadActiveLanguage(fallback: SubtypeId): SubtypeId =
        SubtypeId.fromStoredName(readString(KEY_ACTIVE_LANGUAGE)) ?: fallback

    fun saveActiveLanguage(language: SubtypeId) {
        prefs.edit()
            .putString(KEY_ACTIVE_LANGUAGE, language.name)
            .apply()
    }

    private fun readInt(key: String, default: Int): Int = try {
        prefs.getInt(key, default)
    } catch (_: ClassCastException) {
        default
    }

    private fun readString(key: String): String? = try {
        prefs.getString(key, null)
    } catch (_: ClassCastException) {
        null
    }

    private fun readBoolean(key: String, default: Boolean): Boolean = try {
        prefs.getBoolean(key, default)
    } catch (_: ClassCastException) {
        default
    }

    companion object {
        const val PREFS_NAME = "keybare_config"
        const val KEY_HEIGHT_PERCENT = "height_percent"
        const val KEY_FONT_SCALE_PERCENT = "font_scale_percent"
        const val KEY_SIDE_PADDING_PERCENT = "side_padding_percent"
        const val KEY_PORTRAIT_BOTTOM_PADDING_PERCENT = "portrait_bottom_padding_percent"
        const val KEY_LANDSCAPE_BOTTOM_PADDING_PERCENT = "landscape_bottom_padding_percent"
        const val KEY_SHOW_NUMBER_ROW = "show_number_row"
        const val KEY_SHOW_SPECIAL_CHARS = "show_special_chars"
        const val KEY_SPACE_SWIPE_ENABLED = "space_swipe_enabled"
        const val KEY_DELETE_SWIPE_ENABLED = "delete_swipe_enabled"
        const val KEY_ACTIVE_LANGUAGE = "active_language"
    }
}
