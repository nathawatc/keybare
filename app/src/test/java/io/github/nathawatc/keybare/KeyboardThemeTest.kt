package io.github.nathawatc.keybare

import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.CoreMatchers.not
import org.hamcrest.MatcherAssert.assertThat
import org.junit.Test

class KeyboardThemeTest {
    @Test
    fun lightAndDarkColorResourcesMapToExpectedPlatformSystemTokens() {
        val light = KeyboardTheme.colorResources(isSystemNight = false)
        assertThat(light.background, equalTo(android.R.color.system_surface_container_light))
        assertThat(light.keyFill, equalTo(android.R.color.system_surface_container_lowest_light))
        assertThat(
            light.keyPressedFill,
            equalTo(android.R.color.system_surface_container_highest_light),
        )
        assertThat(
            light.keyFunctionalFill,
            equalTo(android.R.color.system_secondary_container_light),
        )
        assertThat(light.keyFunctionalPressedFill, equalTo(android.R.color.system_accent2_200))
        assertThat(light.keyActionFill, equalTo(android.R.color.system_primary_light))
        assertThat(light.keyActionPressedFill, equalTo(android.R.color.system_accent1_700))
        assertThat(light.keyText, equalTo(android.R.color.system_on_surface_light))
        assertThat(
            light.keyFunctionalContent,
            equalTo(android.R.color.system_on_secondary_container_light),
        )
        assertThat(light.keyActionContent, equalTo(android.R.color.system_on_primary_light))
        assertThat(light.keyShiftActiveContent, equalTo(android.R.color.system_primary_light))
        assertThat(light.keyHintText, equalTo(android.R.color.system_on_surface_variant_light))
        assertThat(
            light.panelBackground,
            equalTo(android.R.color.system_surface_container_high_light),
        )
        assertThat(light.panelBorder, equalTo(android.R.color.system_outline_variant_light))
        assertThat(light.panelSelectedFill, equalTo(android.R.color.system_primary_light))
        assertThat(light.panelText, equalTo(android.R.color.system_on_surface_light))
        assertThat(light.panelSelectedText, equalTo(android.R.color.system_on_primary_light))
        assertThat(
            light.previewBackground,
            equalTo(android.R.color.system_surface_container_highest_light),
        )
        assertThat(light.previewBorder, equalTo(android.R.color.system_outline_variant_light))
        assertThat(light.previewText, equalTo(android.R.color.system_on_surface_light))

        val dark = KeyboardTheme.colorResources(isSystemNight = true)
        assertThat(dark.background, equalTo(android.R.color.system_surface_container_low_dark))
        assertThat(dark.keyFill, equalTo(android.R.color.system_surface_container_high_dark))
        assertThat(dark.keyPressedFill, equalTo(android.R.color.system_surface_bright_dark))
        assertThat(dark.keyFunctionalFill, equalTo(android.R.color.system_secondary_container_dark))
        assertThat(dark.keyFunctionalPressedFill, equalTo(android.R.color.system_accent2_600))
        assertThat(dark.keyActionFill, equalTo(android.R.color.system_primary_dark))
        assertThat(dark.keyActionPressedFill, equalTo(android.R.color.system_accent1_300))
        assertThat(dark.keyText, equalTo(android.R.color.system_on_surface_dark))
        assertThat(
            dark.keyFunctionalContent,
            equalTo(android.R.color.system_on_secondary_container_dark),
        )
        assertThat(dark.keyActionContent, equalTo(android.R.color.system_on_primary_dark))
        assertThat(dark.keyShiftActiveContent, equalTo(android.R.color.system_primary_dark))
        assertThat(dark.keyHintText, equalTo(android.R.color.system_on_surface_variant_dark))
        assertThat(dark.panelBackground, equalTo(android.R.color.system_surface_bright_dark))
        assertThat(dark.panelBorder, equalTo(android.R.color.system_outline_variant_dark))
        assertThat(dark.panelSelectedFill, equalTo(android.R.color.system_primary_dark))
        assertThat(dark.panelText, equalTo(android.R.color.system_on_surface_dark))
        assertThat(dark.panelSelectedText, equalTo(android.R.color.system_on_primary_dark))
        assertThat(dark.previewBackground, equalTo(android.R.color.system_surface_bright_dark))
        assertThat(dark.previewBorder, equalTo(android.R.color.system_outline_variant_dark))
        assertThat(dark.previewText, equalTo(android.R.color.system_on_surface_dark))

        assertThat(dark.background, not(equalTo(light.background)))
        assertThat(dark.keyFill, not(equalTo(light.keyFill)))
        assertThat(dark.keyActionFill, not(equalTo(light.keyActionFill)))
        assertThat(dark.panelBackground, not(equalTo(light.panelBackground)))
    }

    @Test
    fun accentConsistencyAndResolverMappingWorkForAllRoles() {
        for (isNight in listOf(false, true)) {
            val res = KeyboardTheme.colorResources(isNight)
            assertThat(res.keyShiftActiveContent, equalTo(res.keyActionFill))
            assertThat(res.panelSelectedFill, equalTo(res.keyActionFill))
            assertThat(res.panelSelectedText, equalTo(res.keyActionContent))

            val palette = KeyboardTheme.resolvePalette(isNight) { resId -> resId xor 0x55AA55 }
            assertThat(palette.background, equalTo(res.background xor 0x55AA55))
            assertThat(palette.keyFill, equalTo(res.keyFill xor 0x55AA55))
            assertThat(palette.keyPressedFill, equalTo(res.keyPressedFill xor 0x55AA55))
            assertThat(palette.keyFunctionalFill, equalTo(res.keyFunctionalFill xor 0x55AA55))
            assertThat(
                palette.keyFunctionalPressedFill,
                equalTo(res.keyFunctionalPressedFill xor 0x55AA55),
            )
            assertThat(palette.keyActionFill, equalTo(res.keyActionFill xor 0x55AA55))
            assertThat(palette.keyActionPressedFill, equalTo(res.keyActionPressedFill xor 0x55AA55))
            assertThat(palette.keyText, equalTo(res.keyText xor 0x55AA55))
            assertThat(palette.keyFunctionalContent, equalTo(res.keyFunctionalContent xor 0x55AA55))
            assertThat(palette.keyActionContent, equalTo(res.keyActionContent xor 0x55AA55))
            assertThat(
                palette.keyShiftActiveContent,
                equalTo(res.keyShiftActiveContent xor 0x55AA55),
            )
            assertThat(palette.keyHintText, equalTo(res.keyHintText xor 0x55AA55))
            assertThat(palette.panelBackground, equalTo(res.panelBackground xor 0x55AA55))
            assertThat(palette.panelBorder, equalTo(res.panelBorder xor 0x55AA55))
            assertThat(palette.panelSelectedFill, equalTo(res.panelSelectedFill xor 0x55AA55))
            assertThat(palette.panelText, equalTo(res.panelText xor 0x55AA55))
            assertThat(palette.panelSelectedText, equalTo(res.panelSelectedText xor 0x55AA55))
            assertThat(palette.previewBackground, equalTo(res.previewBackground xor 0x55AA55))
            assertThat(palette.previewBorder, equalTo(res.previewBorder xor 0x55AA55))
            assertThat(palette.previewText, equalTo(res.previewText xor 0x55AA55))
        }
    }
}
