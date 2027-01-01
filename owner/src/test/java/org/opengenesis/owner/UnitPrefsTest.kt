package org.opengenesis.owner

import org.junit.Assert.*
import org.junit.Test

class UnitPrefsTest {
    @Test fun climateEndpointsUseLabelsInBothUnits() {
        for (region in listOf(UnitRegion.US, UnitRegion.EU)) {
            val units = UnitPrefs.forRegion(region)
            assertEquals("LO", units.formatTemp(62))
            assertEquals("HI", units.formatTemp(82))
            assertEquals("LO", units.formatTempWithUnit(62))
            assertEquals("HI", units.formatTempWithUnit(82))
            for (f in 63..81) assertEquals(units.numericTemp(f), units.formatTempWithUnit(f))
        }
    }

    @Test fun regionalConversionsUseUsBaseValues() {
        val us = UnitPrefs.forRegion(UnitRegion.US)
        val ca = UnitPrefs.forRegion(UnitRegion.CA)
        val eu = UnitPrefs.forRegion(UnitRegion.EU)
        for (region in listOf(UnitRegion.US, UnitRegion.CA, UnitRegion.EU)) {
            assertEquals(region, UnitPrefs.forRegion(region).detectedRegion())
        }
        assertEquals("100 mi", us.formatDist(100))
        assertEquals("161 km", ca.formatDist(100))
        assertEquals("20°C", eu.formatTempWithUnit(68))
        assertEquals("241" to "kPa", ca.formatPressure(35))
        assertEquals("2.4" to "bar", eu.formatPressure(35))
        assertEquals(15.534, eu.convertEff(4.0, true), 0.001)
        assertEquals(9.409, ca.convertEff(25.0, false), 0.001)
        assertEquals(250.0, us.copy(evEff = EvEffUnit.WH_MI).convertEff(4.0, true), 0.001)
        assertEquals(6.437, us.copy(evEff = EvEffUnit.KM_KWH).convertEff(4.0, true), 0.001)
    }
}
