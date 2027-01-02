package org.opengenesis.owner

import java.time.Instant
import org.junit.Assert.*
import org.junit.Test
import org.opengenesis.core.Report
import org.opengenesis.core.Vehicle

class VehicleLocationTest {
    private val now = Instant.parse("2026-01-02T03:04:05Z")
    private val phone = LiveLocationState(true, 10.0, 10.0, phoneAccuracyMeters = 5f)

    @Test fun compassUsesTrueHeadingAndWrapsAcrossNorth() {
        val points = listOf(10.01 to 10.0, 10.0 to 10.01, 9.99 to 10.0, 10.0 to 9.99)
        points.forEachIndexed { index, (lat, lon) ->
            for (heading in listOf(0f, 90f, 180f, 270f, 359f)) {
                val arrow = computeVehicleBearing(phone.copy(phoneHeadingDeg = heading), lat, lon, now, now)!!
                val expected = (index * 90 - heading + 360) % 360
                val error = (arrow.arrowRotationDeg!! - expected + 540) % 360 - 180
                assertEquals(0f, error, 0.01f)
                assertTrue(arrow.distanceMeters in 1090.0..1113.0)
            }
        }
        assertEquals(listOf(1 to 2, 2 to 129, 129 to 130, 130 to 1), (0..3).map(::displayAxes))
    }

    @Test fun missingHeadingPoorFixAndNearTargetDoNotPointNorth() {
        fun rotation(state: LiveLocationState, lat: Double = 11.0) =
            computeVehicleBearing(state, lat, 10.0, now, now)!!.arrowRotationDeg
        assertNull(rotation(phone))
        assertNull(rotation(phone.copy(phoneHeadingDeg = 45f, phoneAccuracyMeters = 100f)))
        assertNull(rotation(phone.copy(phoneHeadingDeg = 45f), 10.000001))
        assertNull(computeVehicleBearing(phone, 0.0, 0.0, now, now))
        assertTrue(locationAgeLabel(null, now).contains("unknown"))
        assertTrue(locationAgeLabel(now.minusSeconds(900), now).contains("Stale"))
        assertEquals("Updated just now", locationAgeLabel(now, now))
    }

    @Test fun cameraChecksNewerTimestampsAcrossBothProviderFormats() {
        assertTrue(isNewCapture("20260102030404", now.toString(), now))
        assertFalse(isNewCapture(now.toString(), "20260102030405", now))
        assertFalse(isNewCapture(now.toString(), "20260102030404", now))
        assertFalse(isNewCapture("", "20260102030406", now))
        assertFalse(isNewCapture(null, "20260102030404", now))
        assertTrue(isNewCapture(null, "20260102030405", now))
        assertFalse(isNewCapture(null, "20260230010101", now))
        assertFalse(isNewCapture(null, "", now))
        assertFalse(isNewCapture("20260102010000", "20260102020000", now))
        assertTrue(isNewCapture("20260102010000", "20260102030402", now))
    }

    @Test fun originalExportKeepsCameraFileType() {
        assertEquals("jpg" to "image/jpeg", originalImageFormat(byteArrayOf(-1, -40, -1)))
        assertEquals("png" to "image/png", originalImageFormat(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)))
        assertNull(originalImageFormat(byteArrayOf()))
    }

    @Test fun routingWarnsBeforeUsingOldMissingOrFutureDatedFixes() {
        assertFalse(needsRouteConfirmation(now.minusSeconds(899), now))
        assertTrue(needsRouteConfirmation(now.minusSeconds(900), now))
        assertTrue(needsRouteConfirmation(now.plusSeconds(1), now))
        assertTrue(needsRouteConfirmation(null, now))
    }

    @Test fun pinsAndDirectionsPreserveSignedCoordinatesAndEscapeLabels() {
        val point = "39.739234567,-104.990312345"
        val pin = mapLinks(39.739234567, -104.990312345, "Car (A)&B", false)
        val route = mapLinks(39.739234567, -104.990312345, "Car", true)
        assertEquals("geo:0,0?q=$point(Car%20%28A%29%26B)", pin.first())
        assertTrue(pin.last().endsWith("query=$point"))
        assertEquals("google.navigation:q=$point", route.first())
        assertTrue(route.last().endsWith("destination=$point"))
        assertTrue(mapLinks(Double.NaN, 5.0, "", false).isEmpty())
        assertTrue(mapLinks(0.0, 0.0, "", true).isEmpty())
    }

    @Test fun cachedReportsCannotRollBackAnExplicitFix() {
        val explicit = VehicleFix(11.0 to 21.0, now.minusSeconds(15), 3.0, true)
        val status = Report("kia", now, null, null, null, null, lat = 10.0, lon = 20.0,
            locationObserved = now.minusSeconds(90), locationHdop = 5.0)
        assertNull(status.vehicleFix("hyundai"))
        val old = status.vehicleFix("kia")!!
        assertSame(explicit, selectVehicleFix(explicit, old, now))
        assertSame(explicit, selectVehicleFix(explicit, old.copy(requested = true), now))
        assertSame(explicit, selectVehicleFix(explicit, old.copy(observed = null), now))
        assertSame(explicit, selectVehicleFix(explicit, old.copy(observed = now.plusSeconds(60)), now))
        assertSame(explicit, selectVehicleFix(explicit, null, now))
        val updated = old.copy(observed = now)
        assertSame(updated, selectVehicleFix(explicit, updated, now))
        assertSame(updated, selectVehicleFix(explicit.copy(observed = null), updated, now))
    }

    @Test fun revocationClearsCachedAndExplicitPositionsAndRemovesPins() {
        val controls = Controls(ev = false, climate = true, generation = 2, heat = emptyList(), service = Service.KIA)
        val report = Report("kia", now, null, null, null, null, lat = 10.0, lon = 20.0,
            locationObserved = now, locationHdop = 3.0)
        val dashboard = Dashboard(Vehicle("kia", "Kia"), report, controls,
            locationUntilMs = 123L, fix = VehicleFix(11.0 to 21.0, now, 3.0, true))
        val next = dashboard.applyServiceAccess(controls.copy(location = false))
        assertNull(next.fix)
        assertNull(next.report.lat)
        assertNull(next.report.lon)
        assertNull(next.report.locationObserved)
        assertNull(next.report.locationHdop)
        assertEquals(0L, next.locationUntilMs)
        assertFalse(homeCatalog(next.controls).keys.any { it == "locate" || it == "navigate" })
    }

    @Test fun shortcutsFollowCapabilityEvidenceAcrossMakes() {
        for (service in Service.entries) {
            val controls = Controls(ev = false, climate = false, generation = 2, heat = emptyList(),
                service = service, location = true, lights = false, hornLights = false, camera = false)
            val keys = homeCatalog(controls).keys
            assertTrue(keys.containsAll(listOf("locate", "navigate")))
            assertFalse(keys.any { it in listOf("horn", "lights", "capture") })
            assertTrue(homeCatalog(controls.copy(camera = true)).containsKey("capture"))
            assertFalse(homeCatalog(controls.copy(supported = false)).containsKey("locate"))
        }
    }
}
