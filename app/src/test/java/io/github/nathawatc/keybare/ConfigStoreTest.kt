package io.github.nathawatc.keybare

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Test

class ConfigStoreTest {
    @Test
    fun emptyStoreReturnsDefaults() {
        val store = ConfigStore(InMemorySharedPreferences())
        assertEquals(Config(), store.load())
    }

    @Test
    fun saveAndLoadRoundTripsExactNineSettings() {
        val prefs = InMemorySharedPreferences()
        val store = ConfigStore(prefs)
        val saved = Config(
            heightPercent = 42,
            fontScalePercent = 75,
            sidePaddingPercent = 4,
            portraitBottomPaddingPercent = 3,
            landscapeBottomPaddingPercent = 9,
            showNumberRow = true,
            showSpecialChars = false,
            spaceSwipeEnabled = false,
            deleteSwipeEnabled = false,
        )
        store.save(saved)
        assertEquals(saved, store.load())
        assertEquals(
            setOf(
                ConfigStore.KEY_HEIGHT_PERCENT,
                ConfigStore.KEY_FONT_SCALE_PERCENT,
                ConfigStore.KEY_SIDE_PADDING_PERCENT,
                ConfigStore.KEY_PORTRAIT_BOTTOM_PADDING_PERCENT,
                ConfigStore.KEY_LANDSCAPE_BOTTOM_PADDING_PERCENT,
                ConfigStore.KEY_SHOW_NUMBER_ROW,
                ConfigStore.KEY_SHOW_SPECIAL_CHARS,
                ConfigStore.KEY_SPACE_SWIPE_ENABLED,
                ConfigStore.KEY_DELETE_SWIPE_ENABLED,
            ),
            prefs.all.keys,
        )
    }

    @Test
    fun corruptedOrOutOfRangeEntriesFallBackToDefaults() {
        val prefs = InMemorySharedPreferences()
        prefs.data[ConfigStore.KEY_HEIGHT_PERCENT] = "not_an_int"
        prefs.data[ConfigStore.KEY_FONT_SCALE_PERCENT] = 10
        prefs.data[ConfigStore.KEY_SIDE_PADDING_PERCENT] = 99
        prefs.data[ConfigStore.KEY_PORTRAIT_BOTTOM_PADDING_PERCENT] = -2
        prefs.data[ConfigStore.KEY_LANDSCAPE_BOTTOM_PADDING_PERCENT] = 8
        prefs.data[ConfigStore.KEY_SHOW_NUMBER_ROW] = "not_a_boolean"
        prefs.data[ConfigStore.KEY_SHOW_SPECIAL_CHARS] = 123
        prefs.data[ConfigStore.KEY_SPACE_SWIPE_ENABLED] = "false"
        prefs.data[ConfigStore.KEY_DELETE_SWIPE_ENABLED] = 0

        val loaded = ConfigStore(prefs).load()
        assertEquals(Config.DEFAULT_HEIGHT_PERCENT, loaded.heightPercent)
        assertEquals(Config.DEFAULT_FONT_SCALE_PERCENT, loaded.fontScalePercent)
        assertEquals(Config.DEFAULT_SIDE_PADDING_PERCENT, loaded.sidePaddingPercent)
        assertEquals(
            Config.DEFAULT_PORTRAIT_BOTTOM_PADDING_PERCENT,
            loaded.portraitBottomPaddingPercent
        )
        assertEquals(8, loaded.landscapeBottomPaddingPercent)
        assertEquals(false, loaded.showNumberRow)
        assertEquals(true, loaded.showSpecialChars)
        assertEquals(true, loaded.spaceSwipeEnabled)
        assertEquals(true, loaded.deleteSwipeEnabled)
    }

    @Test
    fun activeLanguageFallsBackAndRoundTripsWithoutAffectingConfig() {
        val prefs = InMemorySharedPreferences()
        val store = ConfigStore(prefs)

        assertEquals(SubtypeId.TH_TH, store.loadActiveLanguage(SubtypeId.TH_TH))
        assertEquals(SubtypeId.EN_US, store.loadActiveLanguage(SubtypeId.EN_US))

        prefs.data[ConfigStore.KEY_ACTIVE_LANGUAGE] = 42
        assertEquals(SubtypeId.EN_US, store.loadActiveLanguage(SubtypeId.EN_US))

        prefs.data[ConfigStore.KEY_ACTIVE_LANGUAGE] = "FR_FR"
        assertEquals(SubtypeId.TH_TH, store.loadActiveLanguage(SubtypeId.TH_TH))

        val customConfig = Config(heightPercent = 40, showSpecialChars = false)
        store.save(customConfig)
        store.saveActiveLanguage(SubtypeId.TH_TH)
        assertEquals(SubtypeId.TH_TH, store.loadActiveLanguage(SubtypeId.EN_US))
        assertEquals(customConfig, store.load())

        val updatedConfig = customConfig.copy(heightPercent = 36)
        store.save(updatedConfig)
        assertEquals(SubtypeId.TH_TH, store.loadActiveLanguage(SubtypeId.EN_US))

        store.saveActiveLanguage(SubtypeId.EN_US)
        assertEquals(SubtypeId.EN_US, store.loadActiveLanguage(SubtypeId.TH_TH))
        assertEquals(updatedConfig, store.load())
    }

    private class InMemorySharedPreferences : SharedPreferences {
        val data = LinkedHashMap<String, Any?>()

        override fun getAll(): MutableMap<String, *> = LinkedHashMap(data)

        override fun getString(key: String?, defValue: String?): String? {
            if (!data.containsKey(key)) return defValue
            return data[key] as String?
        }

        override fun getStringSet(
            key: String?,
            defValues: MutableSet<String>?
        ): MutableSet<String>? {
            @Suppress("UNCHECKED_CAST")
            return (data[key] as? MutableSet<String>) ?: defValues
        }

        override fun getInt(key: String?, defValue: Int): Int {
            if (!data.containsKey(key)) return defValue
            return data[key] as Int
        }

        override fun getLong(key: String?, defValue: Long): Long {
            if (!data.containsKey(key)) return defValue
            return data[key] as Long
        }

        override fun getFloat(key: String?, defValue: Float): Float {
            if (!data.containsKey(key)) return defValue
            return data[key] as Float
        }

        override fun getBoolean(key: String?, defValue: Boolean): Boolean {
            if (!data.containsKey(key)) return defValue
            return data[key] as Boolean
        }

        override fun contains(key: String?): Boolean = data.containsKey(key)

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = LinkedHashMap<String, Any?>()
            private var clearAll = false

            override fun putString(key: String?, value: String?) = apply {
                if (key != null) pending[key] = value
            }

            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply {
                if (key != null) pending[key] = values
            }

            override fun putInt(key: String?, value: Int) = apply {
                if (key != null) pending[key] = value
            }

            override fun putLong(key: String?, value: Long) = apply {
                if (key != null) pending[key] = value
            }

            override fun putFloat(key: String?, value: Float) = apply {
                if (key != null) pending[key] = value
            }

            override fun putBoolean(key: String?, value: Boolean) = apply {
                if (key != null) pending[key] = value
            }

            override fun remove(key: String?) = apply {
                if (key != null) pending[key] = REMOVE_SENTINEL
            }

            override fun clear() = apply {
                clearAll = true
            }

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() {
                if (clearAll) data.clear()
                for ((k, v) in pending) {
                    if (v === REMOVE_SENTINEL) data.remove(k) else data[k] = v
                }
            }
        }

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit

        private companion object {
            val REMOVE_SENTINEL = Any()
        }
    }
}
