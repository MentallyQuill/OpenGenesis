package org.opengenesis.core

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class UsGarageTest {
    private val vin = "DEMO0000000000123"
    private val row = """{"vehicleDetails":{"regid":"reg","vin":"$vin","vehicleGeneration":"2","modelCode":"GV70 EV"}}"""
    private val normal = """{"errorCode":"0","enrolledVehicleDetails":[$row]}"""
    private class Fake(val list: String, val response: ReadResponse, val liveResponse: ReadResponse = response) : UsReads {
        var count = 0
        var liveCount = 0
        var closed = false
        override fun enrollment() = ReadResponse(200, list)
        override fun cachedStatus(registration: String, vin: String, generation: Int): ReadResponse {
            assertEquals("reg", registration)
            assertEquals("DEMO0000000000123", vin)
            assertEquals(2, generation)
            count++
            return response
        }
        override fun liveStatus(registration: String, vin: String, generation: Int): ReadResponse {
            assertEquals("reg", registration)
            assertEquals("DEMO0000000000123", vin)
            assertEquals(2, generation)
            liveCount++
            return liveResponse
        }
        override fun close() { closed = true }
    }

    @Test fun stableAccountScopedKeysDisambiguateMatchingLabels() {
        val other = row.replace(vin, "TEST0000000000123").replace("reg\"", "reg2\"")
        val fleet = """{"enrolledVehicleDetails":[$row,$other]}"""
        fun ids(email: String) = UsGarage(Fake(fleet, ReadResponse(200, "")), email).vehicles().map { it.id }
        val keys = ids("test@example.invalid")
        assertEquals("fa888071284c1ae4f3e0c2606153c59d05c1893957fdf504e0025d5fd0f9dbad", keys.first())
        assertEquals(keys, ids(" TEST@example.invalid "))
        assertNotEquals(keys.first(), keys.last())
        assertNotEquals(keys.first(), ids("second@example.invalid").first())
    }

    @Test fun onlyReportedVehicleIsBoundUntilSessionCloses() {
        val other = row.replace(vin, "TEST0000000000123").replace("reg\"", "reg2\"")
        val garage = UsGarage(Fake("""{"enrolledVehicleDetails":[$row,$other]}""",
            ReadResponse(200, """{"vehicleStatus":{"doorLock":true}}""")))
        val (a, b) = garage.vehicles()
        assertFalse(garage.isBoundTo(a.id))
        requireNotNull(garage.cachedStatus(a.id))
        assertTrue(garage.isBoundTo(a.id))
        assertFalse(garage.isBoundTo(b.id))
        garage.close()
        assertFalse(garage.isBoundTo(a.id))
    }

    @Test fun readUsesEnrollmentAndDropsPrivateFields() {
        val fake = Fake(normal, ReadResponse(200, """{"vehicleStatus":{
            "dateTime":"2026-01-01T12:00:00Z","doorLock":false,"airCtrlOn":true,
            "vehicleLocation":{"coord":{"lat":55}},
            "evStatus":{"batteryStatus":78,"drvDistance":[{"rangeByFuel":{
              "evModeRange":{"unit":3,"value":211.0}}}]}}}"""))
        val garage = UsGarage(fake)
        assertNull(garage.cachedStatus("reg"))
        val car = garage.vehicles().single()
        assertFalse(car.toString().contains(vin))
        assertEquals(car, garage.vehicles().single())
        assertEquals(Report(car.id, Instant.parse("2026-01-01T12:00:00Z"), 78, 211, false, true, electricRangeMiles = 211),
            garage.cachedStatus(car.id))
        assertEquals(1, fake.count)
        garage.close()
        assertTrue(fake.closed)
        assertThrows(ReadException::class.java) { garage.vehicles() }
    }

    @Test fun sharedCommunityContract() {
        val json = requireNotNull(javaClass.getResource("/us-ev.json")).readText()
        val garage = UsGarage(Fake(normal, ReadResponse(200, json)))
        val id = garage.vehicles().single().id
        assertEquals(Report(id, Instant.parse("2026-01-01T01:00:00Z"), 70, 180, false, true, electricRangeMiles = 180),
            garage.cachedStatus(id))
    }

    @Test fun electricRangeDoesNotTurnGenericDistanceIntoFuelRange() {
        val status = ReadResponse(200, """{"vehicleStatus":{"fuelLevel":64,"dte":{"unit":3,"value":310},
            "evStatus":{"batteryStatus":32,"drvDistance":[{"rangeByFuel":{"evModeRange":{"unit":3,"value":14}}}]}}}""")
        val garage = UsGarage(Fake(normal, status))
        val report = requireNotNull(garage.cachedStatus(garage.vehicles().single().id))
        assertEquals(14, report.electricRangeMiles)
        assertNull(report.fuelRangeMiles)
        assertNull(report.combinedRangeMiles)
    }

    @Test fun sharedVinHasSeparateAuthorizationsAndSeparateRanges() {
        val status = ReadResponse(200, """{"vehicleStatus":{"fuelLevel":64,"dte":{"unit":3,"value":310},
            "evStatus":{"batteryStatus":32,"drvDistance":[{"rangeByFuel":{"evModeRange":{"unit":3,"value":14},
                "gasModeRange":{"unit":3,"value":285},"totalAvailableRange":{"unit":3,"value":299}}}]}}}""")
        val first = UsGarage(Fake(normal, status), "kia:us:one@example.invalid")
        val second = UsGarage(Fake(normal, status), "kia:us:two@example.invalid")
        val a = first.vehicles().single().id
        val b = second.vehicles().single().id
        assertNotEquals(a, b)
        assertNotNull(first.physicalId(a))
        assertEquals(first.physicalId(a), second.physicalId(b))
        assertNull(first.cachedStatus(b))
        val r = requireNotNull(first.cachedStatus(a))
        assertEquals(14, r.electricRangeMiles)
        assertEquals(285, r.fuelRangeMiles)
        assertEquals(299, r.combinedRangeMiles)
        assertEquals(32, r.battery)
        assertEquals(64, r.fuelLevel)
    }

    @Test fun unknownIsNotLockedOrOff() {
        val garage = UsGarage(Fake(normal, ReadResponse(200, """{"vehicleStatus":{
            "dateTime":"?", "doorLock":"unknown","evStatus":{"batteryStatus":101,
            "drvDistance":[{"rangeByFuel":{"evModeRange":{"unit":1,"value":100}}}]}}}""")))
        val id = garage.vehicles().single().id
        assertEquals(Report(id, null, null, null, null, null), garage.cachedStatus(id))
    }

    @Test fun rejectAmbiguousOrInvalidEnrollments() {
        for (input in listOf("{}", "broken", normal.replace("\"0\"", "\"401\""), normal.replace(row, "$row,$row"), normal.replace(vin,""))) {
            val fake = Fake(input, ReadResponse(200, "{}"))
            assertThrows(ReadException::class.java) { UsGarage(fake).vehicles() }
            assertEquals(0, fake.count)
        }
        val cancelled = """{"enrolledVehicleDetails":[{"vehicleDetails":{"enrollmentStatus":"CANCELLED"}}]}"""
        assertTrue(UsGarage(Fake(cancelled, ReadResponse(200, "{}"))).vehicles().isEmpty())
    }

    @Test fun noRetriesOrWakeOnErrors() {
        for (code in listOf(401,403,429,502,200)) {
            val fake = Fake(normal, ReadResponse(code, """{"vehicleStatus":{"vin":"another"}}"""))
            val garage = UsGarage(fake)
            val id = garage.vehicles().single().id
            val failure = assertThrows(ReadException::class.java) { garage.cachedStatus(id) }
            assertEquals(when (code) {
                401,403 -> ReadFailure.AUTHORIZATION
                429 -> ReadFailure.THROTTLED
                502 -> ReadFailure.UNAVAILABLE
                else -> ReadFailure.INVALID
            }, failure.reason)
            assertThrows(ReadException::class.java) { garage.cachedStatus(id) }
            assertEquals(1, fake.count)
        }
    }

    @Test fun liveStatusUsesLiveEndpoint() {
        val cached = ReadResponse(200, """{"vehicleStatus":{"dateTime":"2026-01-01T12:00:00Z","doorLock":true,"airCtrlOn":false}}""")
        val live = ReadResponse(200, """{"vehicleStatus":{"dateTime":"2026-01-01T12:02:00Z","doorLock":true,"airCtrlOn":true}}""")
        val fake = Fake(normal, cached, live)
        val garage = UsGarage(fake)
        val id = garage.vehicles().single().id
        assertEquals(false, garage.status(id, live = false)?.climateOn)
        assertEquals(true, garage.status(id, live = true)?.climateOn)
        assertEquals(1, fake.count)
        assertEquals(1, fake.liveCount)
    }

    @Test fun parkedIgnitionDoesNotImplyDrivingOrUnpluggedClimate() {
        fun flow(transmission: String, plug: String, climate: Boolean = true): EnergyFlow {
            val response = ReadResponse(200, """{"vehicleStatus":{
                "dateTime":"2026-01-01T12:00:00Z","ign3":true,"engine":true,
                "transCond":$transmission,"airCtrlOn":$climate,
                "evStatus":{"batteryCharge":false,"batteryPlugin":$plug}
            }}""")
            val garage = UsGarage(Fake(normal, response))
            return requireNotNull(garage.cachedStatus(garage.vehicles().single().id)).energyFlowDirection(java.time.Instant.parse("2026-01-01T12:00:01Z"))
        }
        assertEquals(EnergyFlow.IDLE, flow("true", "2"))
        assertEquals(EnergyFlow.IDLE, flow("null", "null"))
        assertEquals(EnergyFlow.DRAINING, flow("true", "0"))
        assertEquals(EnergyFlow.IDLE, flow("false", "null"))
        assertEquals(EnergyFlow.IDLE, flow("false", "0", climate = false))
    }

    @Test fun onlyExplicitWindowFlagsTriggerOpenWarnings() {
        fun windows(fields: String): List<Boolean> {
            val response = ReadResponse(200, """{"vehicleStatus":{
                "dateTime":"2026-01-01T12:00:00Z","doorLock":true,"airCtrlOn":false,
                "windowOpen":{$fields}
            }}""")
            val garage = UsGarage(Fake(normal, response))
            return requireNotNull(garage.cachedStatus(garage.vehicles().single().id)).windowsOpen
        }
        val levels = """"flOpenLevel":1,"frOpenLevel":2,"blOpenLevel":100,"brOpenLevel":255"""
        assertEquals(List(4) { false }, windows(""""frontLeft":0,"frontRight":false,"backLeft":"0","backRight":0,$levels"""))
        assertEquals(List(4) { false }, windows(levels))
        assertEquals(List(4) { false }, windows(""""frontLeft":2,"frontRight":255,"backLeft":null,"backRight":"unknown""""))
        assertEquals(listOf(false, true, true, false), windows(""""frontRight":true,"backLeft":"1","frOpenLevel":0"""))
        assertEquals(List(4) { true }, windows(""""frontLeft":1,"frontRight":1,"backLeft":true,"backRight":true"""))
    }

    @Test fun parsesHealthChargingAndCoordinates() {
        val rich = ReadResponse(200, """{"vehicleStatus":{
            "dateTime":"2026-01-01T12:00:00Z","doorLock":true,"airCtrlOn":false,
            "ign3":false,"engine":false,"transCond":true,"trunkOpen":true,
            "battery":{"batSoc":82},"washerFluidStatus":true,"smartKeyBatteryWarning":false,
            "tirePressure":{"tirePressureFrontLeft":36,"tirePressureFrontRight":36,"tirePressureRearLeft":31,"tirePressureRearRight":255},
            "tirePressureLamp":{"tirePressureWarningLampRearLeft":1},
            "windowOpen":{"frontLeft":1,"flOpenLevel":2},
            "vehicleLocation":{"coord":{"lat":39.7392,"lon":-104.9903}},
            "evStatus":{"batteryStatus":74,"batteryCharge":true,"batteryPlugin":2,
              "drvDistance":[{"rangeByFuel":{"evModeRange":{"unit":3,"value":178}}}],
              "reservChargeInfos":{"targetSOClist":[{"plugType":0,"targetSOClevel":90},{"plugType":1,"targetSOClevel":80}]},
              "remainTime2":{"atc":{"value":24,"unit":4},"etc1":{"value":18,"unit":4},"etc3":{"value":45,"unit":4}}}
        }}""")
        val garage = UsGarage(Fake(normal, rich))
        val id = garage.vehicles().single().id
        val r = requireNotNull(garage.cachedStatus(id))
        assertEquals(true, r.charging)
        assertEquals(true, r.pluggedIn)
        assertEquals(80, r.acChargeLimit)
        assertEquals(90, r.dcChargeLimit)
        assertEquals(24, r.chargeRemainMin)
        assertEquals(45, r.chargeEstL2Min)
        assertEquals(18, r.chargeEstDcMin)
        assertEquals(82, r.battery12v)
        assertEquals(listOf(36, 36, 31, null), r.tirePsi)
        assertEquals(listOf(false, false, true, false), r.tireWarnings)
        assertEquals("PSI (partial)", r.tpmsSummary)
        assertEquals(listOf(true, false, false, false), r.windowsOpen)
        assertEquals(true, r.trunkOpen)
        assertEquals(true, r.washerFluidLow)
        assertEquals(39.7392, r.lat!!, 0.0001)
        assertEquals(-104.9903, r.lon!!, 0.0001)
    }

    @Test fun parsesDecimalKpaBarAndLampOnlyTpms() {
        val mixed = ReadResponse(200, """{"vehicleStatus":{
            "dateTime":"2026-01-01T12:00:00Z",
            "tirePressure":{"frontLeft":35.6,"frontRight":248,"rearLeft":2.5,"rearRight":{"value":241,"unit":1}}
        }}""")
        val g1 = UsGarage(Fake(normal, mixed))
        val r1 = requireNotNull(g1.cachedStatus(g1.vehicles().single().id))
        assertEquals(listOf(36, 36, 36, 35), r1.tirePsi)
        assertEquals("PSI", r1.tpmsSummary)

        val lampsOnly = ReadResponse(200, """{"vehicleStatus":{
            "dateTime":"2026-01-01T12:00:00Z",
            "tirePressureLamp":{"tirePressureWarningLampAll":0,"tirePressureWarningLampFrontLeft":0,"tirePressureWarningLampFrontRight":0,"tirePressureWarningLampRearLeft":0,"tirePressureWarningLampRearRight":0}
        }}""")
        val g2 = UsGarage(Fake(normal, lampsOnly))
        val r2 = requireNotNull(g2.cachedStatus(g2.vehicles().single().id))
        assertEquals(listOf(null, null, null, null), r2.tirePsi)
        assertEquals(listOf(true, true, true, true), r2.tireLampKnown)
        assertEquals(listOf(false, false, false, false), r2.tireWarnings)
        assertEquals("Lamps only", r2.tpmsSummary)
    }

    @Test fun parsesOdometerFromEnrollmentAndStatus() {
        val enrollWithOdo = """{"errorCode":"0","enrolledVehicleDetails":[{"vehicleDetails":{"regid":"reg","vin":"$vin","vehicleGeneration":"2","modelCode":"GV70 EV","odometer":"14288.5"}}]}"""
        val statusWithOdo = ReadResponse(200, """{"vehicleStatus":{"dateTime":"2026-01-01T12:00:00Z","odometer":14302.4,"evStatus":{"batteryStatus":75}}}""")
        val g = UsGarage(Fake(enrollWithOdo, statusWithOdo))
        val car = g.vehicles().single()
        assertEquals(14288.5, car.odometerMiles!!, 0.01)
        val r = requireNotNull(g.cachedStatus(car.id))
        assertEquals(14302.4, r.odometerMiles!!, 0.01)
    }
}
