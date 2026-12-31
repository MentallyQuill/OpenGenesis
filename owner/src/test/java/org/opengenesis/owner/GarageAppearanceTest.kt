package org.opengenesis.owner

import org.junit.Assert.*
import org.junit.Test

class GarageAppearanceTest {
    @Test fun missingOrInvalidChoicesNeverSupplyDefaults() {
        assertFalse(GarageAppearance.fromSaved(null, 2026, "WHT").complete)
        assertFalse(GarageAppearance.fromSaved("GV80_SUV", -1, "WHT").complete)
        assertFalse(GarageAppearance.fromSaved("GV80_SUV", 2018, "WHT").complete)
        assertFalse(GarageAppearance.fromSaved("GV80_SUV", 2026, "unknown").complete)
        assertFalse(GarageAppearance.fromSaved("2026 GV80", 2026, "WHT").complete)
    }

    @Test fun savedProfileSurvivesAndChangesRequireExplicitChoices() {
        val saved = GarageAppearance.fromSaved("GV80_SUV", 2025, "NRB")
        assertTrue(saved.complete)
        assertEquals("NRB", saved.paint?.code)
        assertEquals(saved, saved.chooseYear(2025))
        assertNull(saved.chooseYear(2026).paint)
        val other = saved.chooseModel(GenesisModelSilhouette.GV80_COUPE)
        assertNull(other.year)
        assertNull(other.paint)
        assertTrue(saved.complete)
    }

    @Test fun customPaintRoundTripsWithoutCatalogEntry() {
        val paint = customGenesisPaint(0xFF123456.toInt())
        val saved = GarageAppearance.fromSaved("GV80_SUV", 2025, paint.code)
        assertTrue(saved.complete)
        assertEquals(paint, saved.paint)
        assertEquals(0xFF123456.toInt(), saved.paint?.tintColor)
        assertEquals("Custom #123456", saved.paint?.name)
        assertNull(GarageAppearance.fromSaved("GV80_SUV", 2025, "CUSTOM:#not-a-color").paint)
    }

    @Test fun incompleteCustomProfilesRequireIdentityBeforeBeingConfigured() {
        val incomplete = CustomProfile("Genesis", "", 0, Drive.UNKNOWN, "Unknown", "Unknown", "")
        assertFalse(incomplete.appearance().complete)
        val configured = CustomProfile("Genesis", "GV70", 2025, Drive.EV, "Unknown", "Unknown", "")
        assertTrue(configured.appearance().complete)
        val invalidYear = CustomProfile("Genesis", "GV70", 1800, Drive.GAS, "Unknown", "Unknown", "")
        assertFalse(invalidYear.appearance().complete)
        val unsupportedMake = CustomProfile("Other", "Custom", 2025, Drive.GAS, "Unknown", "Unknown", "")
        assertFalse(unsupportedMake.appearance().complete)
    }
}
