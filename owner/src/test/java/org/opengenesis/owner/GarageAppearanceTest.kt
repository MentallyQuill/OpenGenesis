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
}
