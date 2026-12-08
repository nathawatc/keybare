package io.github.nathawatc.keybare

import android.content.SharedPreferences
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.MatcherAssert.assertThat
import org.junit.Test

class ConfigStoreTest {
    @Test
    fun emptyStoreReturnsDefaults() {
        val store = ConfigStore(InMemorySharedPreferences())
        assertThat(store.load(), equalTo(Config()))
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
        assertThat(store.load(), equalTo(saved))
        assertThat(
            prefs.all.keys,
            equalTo(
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
                )
            ),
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
        assertThat(loaded.heightPercent, equalTo(Config.DEFAULT_HEIGHT_PERCENT))
        assertThat(loaded.fontScalePercent, equalTo(Config.DEFAULT_FONT_SCALE_PERCENT))
        assertThat(loaded.sidePaddingPercent, equalTo(Config.DEFAULT_SIDE_PADDING_PERCENT))
        assertThat(
            loaded.portraitBottomPaddingPercent,
            equalTo(Config.DEFAULT_PORTRAIT_BOTTOM_PADDING_PERCENT),
        )
        assertThat(loaded.landscapeBottomPaddingPercent, equalTo(8))
        assertThat(loaded.showNumberRow, equalTo(false))
        assertThat(loaded.showSpecialChars, equalTo(true))
        assertThat(loaded.spaceSwipeEnabled, equalTo(true))
        assertThat(loaded.deleteSwipeEnabled, equalTo(true))
    }

    @Test
    fun activeLanguageFallsBackAndRoundTripsWithoutAffectingConfig() {
        val prefs = InMemorySharedPreferences()
        val store = ConfigStore(prefs)

        assertThat(store.loadActiveLanguage(SubtypeId.TH_TH), equalTo(SubtypeId.TH_TH))
        assertThat(store.loadActiveLanguage(SubtypeId.EN_US), equalTo(SubtypeId.EN_US))

        prefs.data[ConfigStore.KEY_ACTIVE_LANGUAGE] = 42
        assertThat(store.loadActiveLanguage(SubtypeId.EN_US), equalTo(SubtypeId.EN_US))

        prefs.data[ConfigStore.KEY_ACTIVE_LANGUAGE] = "FR_FR"
        assertThat(store.loadActiveLanguage(SubtypeId.TH_TH), equalTo(SubtypeId.TH_TH))

        val customConfig = Config(heightPercent = 40, showSpecialChars = false)
        store.save(customConfig)
        store.saveActiveLanguage(SubtypeId.TH_TH)
        assertThat(store.loadActiveLanguage(SubtypeId.EN_US), equalTo(SubtypeId.TH_TH))
        assertThat(store.load(), equalTo(customConfig))

        val updatedConfig = customConfig.copy(heightPercent = 36)
        store.save(updatedConfig)
        assertThat(store.loadActiveLanguage(SubtypeId.EN_US), equalTo(SubtypeId.TH_TH))

        store.saveActiveLanguage(SubtypeId.EN_US)
        assertThat(store.loadActiveLanguage(SubtypeId.TH_TH), equalTo(SubtypeId.EN_US))
        assertThat(store.load(), equalTo(updatedConfig))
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
