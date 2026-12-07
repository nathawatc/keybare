package io.github.nathawatc.keybare

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class KeyboardThemeTest {
    @Test
    fun lightAndDarkColorResourcesMapToExpectedPlatformSystemTokens() {
        val light = KeyboardTheme.colorResources(isSystemNight = false)
        assertEquals(android.R.color.system_surface_container_light, light.background)
        assertEquals(android.R.color.system_surface_container_lowest_light, light.keyFill)
        assertEquals(android.R.color.system_surface_container_highest_light, light.keyPressedFill)
        assertEquals(android.R.color.system_secondary_container_light, light.keyFunctionalFill)
        assertEquals(android.R.color.system_accent2_200, light.keyFunctionalPressedFill)
        assertEquals(android.R.color.system_primary_light, light.keyActionFill)
        assertEquals(android.R.color.system_accent1_700, light.keyActionPressedFill)
        assertEquals(android.R.color.system_on_surface_light, light.keyText)
        assertEquals(
            android.R.color.system_on_secondary_container_light,
            light.keyFunctionalContent
        )
        assertEquals(android.R.color.system_on_primary_light, light.keyActionContent)
        assertEquals(android.R.color.system_primary_light, light.keyShiftActiveContent)
        assertEquals(android.R.color.system_on_surface_variant_light, light.keyHintText)
        assertEquals(android.R.color.system_surface_container_high_light, light.panelBackground)
        assertEquals(android.R.color.system_outline_variant_light, light.panelBorder)
        assertEquals(android.R.color.system_primary_light, light.panelSelectedFill)
        assertEquals(android.R.color.system_on_surface_light, light.panelText)
        assertEquals(android.R.color.system_on_primary_light, light.panelSelectedText)
        assertEquals(
            android.R.color.system_surface_container_highest_light,
            light.previewBackground
        )
        assertEquals(android.R.color.system_outline_variant_light, light.previewBorder)
        assertEquals(android.R.color.system_on_surface_light, light.previewText)

        val dark = KeyboardTheme.colorResources(isSystemNight = true)
        assertEquals(android.R.color.system_surface_container_low_dark, dark.background)
        assertEquals(android.R.color.system_surface_container_high_dark, dark.keyFill)
        assertEquals(android.R.color.system_surface_bright_dark, dark.keyPressedFill)
        assertEquals(android.R.color.system_secondary_container_dark, dark.keyFunctionalFill)
        assertEquals(android.R.color.system_accent2_600, dark.keyFunctionalPressedFill)
        assertEquals(android.R.color.system_primary_dark, dark.keyActionFill)
        assertEquals(android.R.color.system_accent1_300, dark.keyActionPressedFill)
        assertEquals(android.R.color.system_on_surface_dark, dark.keyText)
        assertEquals(android.R.color.system_on_secondary_container_dark, dark.keyFunctionalContent)
        assertEquals(android.R.color.system_on_primary_dark, dark.keyActionContent)
        assertEquals(android.R.color.system_primary_dark, dark.keyShiftActiveContent)
        assertEquals(android.R.color.system_on_surface_variant_dark, dark.keyHintText)
        assertEquals(android.R.color.system_surface_bright_dark, dark.panelBackground)
        assertEquals(android.R.color.system_outline_variant_dark, dark.panelBorder)
        assertEquals(android.R.color.system_primary_dark, dark.panelSelectedFill)
        assertEquals(android.R.color.system_on_surface_dark, dark.panelText)
        assertEquals(android.R.color.system_on_primary_dark, dark.panelSelectedText)
        assertEquals(android.R.color.system_surface_bright_dark, dark.previewBackground)
        assertEquals(android.R.color.system_outline_variant_dark, dark.previewBorder)
        assertEquals(android.R.color.system_on_surface_dark, dark.previewText)

        assertNotEquals(light.background, dark.background)
        assertNotEquals(light.keyFill, dark.keyFill)
        assertNotEquals(light.keyActionFill, dark.keyActionFill)
        assertNotEquals(light.panelBackground, dark.panelBackground)
    }

    @Test
    fun accentConsistencyAndResolverMappingWorkForAllRoles() {
        for (isNight in listOf(false, true)) {
            val res = KeyboardTheme.colorResources(isNight)
            assertEquals(res.keyActionFill, res.keyShiftActiveContent)
            assertEquals(res.keyActionFill, res.panelSelectedFill)
            assertEquals(res.keyActionContent, res.panelSelectedText)

            val palette = KeyboardTheme.resolvePalette(isNight) { resId -> resId xor 0x55AA55 }
            assertEquals(res.background xor 0x55AA55, palette.background)
            assertEquals(res.keyFill xor 0x55AA55, palette.keyFill)
            assertEquals(res.keyPressedFill xor 0x55AA55, palette.keyPressedFill)
            assertEquals(res.keyFunctionalFill xor 0x55AA55, palette.keyFunctionalFill)
            assertEquals(
                res.keyFunctionalPressedFill xor 0x55AA55,
                palette.keyFunctionalPressedFill
            )
            assertEquals(res.keyActionFill xor 0x55AA55, palette.keyActionFill)
            assertEquals(res.keyActionPressedFill xor 0x55AA55, palette.keyActionPressedFill)
            assertEquals(res.keyText xor 0x55AA55, palette.keyText)
            assertEquals(res.keyFunctionalContent xor 0x55AA55, palette.keyFunctionalContent)
            assertEquals(res.keyActionContent xor 0x55AA55, palette.keyActionContent)
            assertEquals(res.keyShiftActiveContent xor 0x55AA55, palette.keyShiftActiveContent)
            assertEquals(res.keyHintText xor 0x55AA55, palette.keyHintText)
            assertEquals(res.panelBackground xor 0x55AA55, palette.panelBackground)
            assertEquals(res.panelBorder xor 0x55AA55, palette.panelBorder)
            assertEquals(res.panelSelectedFill xor 0x55AA55, palette.panelSelectedFill)
            assertEquals(res.panelText xor 0x55AA55, palette.panelText)
            assertEquals(res.panelSelectedText xor 0x55AA55, palette.panelSelectedText)
            assertEquals(res.previewBackground xor 0x55AA55, palette.previewBackground)
            assertEquals(res.previewBorder xor 0x55AA55, palette.previewBorder)
            assertEquals(res.previewText xor 0x55AA55, palette.previewText)
        }
    }
}
