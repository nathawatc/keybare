package io.github.nathawatc.keybare

import org.junit.Assert.assertEquals
import org.junit.Test

class ConfigTest {
    @Test
    fun defaultsMatchSpecification() {
        val config = Config()
        assertEquals(34, config.heightPercent)
        assertEquals(100, config.fontScalePercent)
        assertEquals(1, config.sidePaddingPercent)
        assertEquals(0, config.portraitBottomPaddingPercent)
        assertEquals(0, config.landscapeBottomPaddingPercent)
        assertEquals(ThemeMode.SYSTEM, config.themeMode)
        assertEquals(false, config.showNumberRow)
    }

    @Test
    fun validBoundaryValuesAreAccepted() {
        val minConfig = Config.fromRaw(20, 50, 0, 0, 0, "LIGHT", showNumberRow = false)
        assertEquals(20, minConfig.heightPercent)
        assertEquals(50, minConfig.fontScalePercent)
        assertEquals(0, minConfig.sidePaddingPercent)
        assertEquals(0, minConfig.portraitBottomPaddingPercent)
        assertEquals(0, minConfig.landscapeBottomPaddingPercent)
        assertEquals(ThemeMode.LIGHT, minConfig.themeMode)
        assertEquals(false, minConfig.showNumberRow)

        val maxConfig = Config.fromRaw(50, 100, 8, 8, 12, "DARK", showNumberRow = true)
        assertEquals(50, maxConfig.heightPercent)
        assertEquals(100, maxConfig.fontScalePercent)
        assertEquals(8, maxConfig.sidePaddingPercent)
        assertEquals(8, maxConfig.portraitBottomPaddingPercent)
        assertEquals(12, maxConfig.landscapeBottomPaddingPercent)
        assertEquals(ThemeMode.DARK, maxConfig.themeMode)
        assertEquals(true, maxConfig.showNumberRow)
    }

    @Test
    fun invalidOrNullValuesResolveToDefaults() {
        val low = Config.fromRaw(19, 49, -1, -1, -1, null)
        assertEquals(Config(), low)

        val high = Config.fromRaw(51, 101, 9, 9, 13, "INVALID_THEME")
        assertEquals(Config(), high)

        val wrongCase = Config.fromRaw(30, 80, 2, 3, 4, "light")
        assertEquals(30, wrongCase.heightPercent)
        assertEquals(80, wrongCase.fontScalePercent)
        assertEquals(2, wrongCase.sidePaddingPercent)
        assertEquals(3, wrongCase.portraitBottomPaddingPercent)
        assertEquals(4, wrongCase.landscapeBottomPaddingPercent)
        assertEquals(ThemeMode.SYSTEM, wrongCase.themeMode)
    }

    @Test
    fun bottomPaddingFollowsOrientation() {
        val config = Config(
            portraitBottomPaddingPercent = 3,
            landscapeBottomPaddingPercent = 10,
        )
        assertEquals(3, config.bottomPaddingPercent(isLandscape = false))
        assertEquals(10, config.bottomPaddingPercent(isLandscape = true))
    }
}
