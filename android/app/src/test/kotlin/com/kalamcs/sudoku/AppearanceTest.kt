// Copyright (c) 2026 Kalam Shah
// SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0

package com.kalamcs.sudoku

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceTest {
    @Test fun defaultIsOceanBlueLightEvenOnADarkDevice() {
        val settings = AppearanceSettings.fromKeys(null, null)
        assertEquals(GameTheme.OCEAN, settings.theme)
        assertEquals(AppearanceMode.LIGHT, settings.mode)
        assertFalse(settings.palette(systemDark = true).dark)
        assertEquals(KeypadLayout.AUTO, settings.keypadLayout)
        assertEquals(EntryOrder.CELL_FIRST, settings.entryOrder)
        assertEquals(settings, AppearanceSettings.fromKeys("unknown", "unknown"))
    }

    @Test fun entryOrderHasAnIndependentPreference() {
        val settings = AppearanceSettings.fromKeys("dark", "rose", "three_minutes", "row", "digit_first")
        assertEquals(EntryOrder.DIGIT_FIRST, settings.entryOrder)
        assertEquals(KeypadLayout.ROW, settings.keypadLayout)
        assertEquals(GameTheme.ROSE, settings.theme)
        assertEquals(EntryOrder.CELL_FIRST, AppearanceSettings.fromKeys(null, null, entryOrder = "invalid").entryOrder)
    }

    @Test fun keypadSettingMigratesIndependentlyOfAppearanceAndScreenTimeout() {
        val appearance = AppearanceSettings(AppearanceMode.DARK, GameTheme.ROSE, ScreenTimeout.THREE_MINUTES)
        assertEquals(appearance, AppearanceSettings.fromKeys("dark", "rose", "three_minutes", "unknown"))
        for (layout in KeypadLayout.entries) {
            assertEquals(appearance.copy(keypadLayout = layout),
                AppearanceSettings.fromKeys("dark", "rose", "three_minutes", layout.key))
        }
    }

    @Test fun systemModeFollowsDeviceAndDarkOverrideIsIndependent() {
        val system = AppearanceSettings.fromKeys("system", "purple")
        assertEquals(GameTheme.PURPLE, system.theme)
        assertFalse(system.palette(systemDark = false).dark)
        assertTrue(system.palette(systemDark = true).dark)
        assertNotEquals(system.palette(systemDark = false).surface, system.palette(systemDark = true).surface)
        assertTrue(system.copy(mode = AppearanceMode.DARK).palette(systemDark = false).dark)
    }

    @Test fun removedPaletteKeysFallBackWithoutChangingModeOrScreenTimeout() {
        for (key in listOf("fluent", "nord", "catppuccin", "material")) {
            assertEquals(AppearanceSettings(AppearanceMode.DARK, GameTheme.OCEAN, ScreenTimeout.THREE_MINUTES),
                AppearanceSettings.fromKeys("dark", key, "three_minutes"))
        }
    }

    @Test fun pencilMarksAndControlsStayReadableInEveryPalette() {
        for (theme in GameTheme.entries) {
            for (dark in listOf(false, true)) {
                val palette = theme.palette(dark)
                val label = "${theme.label} (${if (dark) "dark" else "light"})"
                assertTrue("$label foreground", colorContrast(palette.ink, palette.surface) >= 4.5)
                assertTrue("$label filled button", colorContrast(palette.onAccent, palette.accent) >= 4.5)
                assertNotEquals("$label given and entered digits", palette.givenDigit, palette.enteredDigit)
                for (background in listOf(palette.selectedCell, palette.matchingCell)) {
                    assertTrue("$label highlighted given digit", colorContrast(palette.givenDigit, background) >= 4.5)
                    assertTrue("$label highlighted entered digit", colorContrast(palette.enteredDigit, background) >= 4.5)
                }
                assertTrue("$label matching outline", colorContrast(palette.accent, palette.relatedCell) >= 2.0)
                assertTrue("$label completed keypad digit", colorContrast(palette.completedKeyInk, palette.completedKey) >= 3)
                assertTrue("$label keypad count", colorContrast(palette.muted, palette.toolbarSurface) >= 4.5)
                assertTrue("$label selected notes", colorContrast(palette.ink, palette.selectedCell) >= 4.5)
                assertTrue("$label matching notes", colorContrast(palette.ink, palette.noteMarker) >= 4.5)
                assertTrue("$label ordinary notes", colorContrast(palette.muted, palette.relatedCell) >= 4.5)
                assertTrue("$label error notes", colorContrast(palette.error, palette.errorSurface) >= 4.5)
                for (background in listOf(palette.surface, palette.selectedCell, palette.relatedCell)) {
                    assertTrue("$label conflicting notes", colorContrast(palette.error, background) >= 4.5)
                }
                assertTrue("$label active control", colorContrast(palette.accentInk, palette.selectedCell) >= 4.5)
                assertTrue("$label entered digit", colorContrast(palette.accentInk, palette.relatedCell) >= 4.5)
                assertTrue("$label technique title", colorContrast(palette.accentInk, palette.toolbarSurface) >= 4.5)
                assertTrue("$label feedback success", colorContrast(palette.successInk, palette.successSurface) >= 4.5)
            }
        }
    }

}
