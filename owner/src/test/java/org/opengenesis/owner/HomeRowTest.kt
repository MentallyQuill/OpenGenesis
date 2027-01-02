package org.opengenesis.owner

import org.junit.Assert.*
import org.junit.Test
import org.opengenesis.core.Remote

class HomeRowTest {
    private val car = Controls(ev = true, climate = true, generation = 3, heat = emptyList())

    @Test fun legacyPinsSurviveAndOnlySupportedButtonsAppear() {
        val old = listOf("lock", "unlock", "climate", "lights", "horn")
        assertEquals(old, effectiveHomeControls(old, car))
        assertEquals(DEFAULT_HOME_CONTROLS, effectiveHomeControls(old, car.copy(service = Service.KIA, lights = false, hornLights = false, camera = false)))
        assertEquals(17, homeCatalog(car).size)
        val reduced = car.copy(service = Service.HYUNDAI, charging = false, climate = false,
            camera = false, lights = false, hornLights = false, location = false)
        assertEquals(setOf("lock", "unlock", "efficiency", "activity", "telemetry"), homeCatalog(reduced).keys)
        val profile = car.copy(camera = false, location = false, limits = false)
        assertTrue(homeCatalog(profile).keys.intersect(setOf("capture", "navigate", "locate", "boost")).isEmpty())
    }

    @Test fun allPinsRespectVehicleCapabilitiesAcrossServices() {
        val readOnly = setOf("efficiency", "activity", "telemetry")
        val locks = setOf("lock", "unlock")
        val climate = setOf("climate", "start", "stop")
        val position = setOf("locate", "navigate")
        val charging = setOf("charge", "charge_start", "charge_stop")
        val saved = HOME_CONTROL_SPEC_MAP.keys.toList()
        for (service in Service.entries) {
            val gas = Controls(ev = false, climate = true, generation = 2, heat = emptyList(),
                service = service, lights = false, hornLights = false, camera = false)
            val base = readOnly + locks + climate + position
            val plug = gas.copy(drive = Drive.PHEV, charging = true)
            val cases = listOf(
                gas to base,
                gas.copy(supported = false) to readOnly,
                gas.copy(locks = false, location = false) to readOnly + climate,
                gas.copy(climate = false, lights = true) to base - climate + "lights",
                gas.copy(hornLights = true, camera = true) to base + setOf("horn", "capture"),
                plug to base + charging,
                plug.copy(limits = true) to base + charging + "boost",
                gas.copy(ev = true, drive = Drive.EV, charging = true, limits = true,
                    hornLights = true, lights = true, camera = true) to saved.toSet()
            )
            for ((profile, allowed) in cases) {
                assertEquals(allowed, homeCatalog(profile).keys)
                assertEquals(saved.filter { it in allowed }, effectiveHomeControls(saved, profile))
                for (id in allowed) for (active in listOf(false, true)) {
                    homeCommand(id, active, active)?.let { assertTrue(profile.permits(it)) }
                }
            }
        }
    }

    @Test fun rowBreaksAndAllPinsRoundTripWithExistingPreferenceEncoding() {
        val all = HOME_CONTROL_SPEC_MAP.keys.toList()
        val items = all.take(7) + ROW_BREAK + all.drop(7)
        assertEquals(items, sanitizeHomeControls(items.joinToString(",").split(",")))
        assertEquals(listOf("lock","|","stop"), sanitizeHomeControls(listOf("|"," LOCK ","|","lock","bad","|","stop","|")))
        assertEquals(DEFAULT_HOME_CONTROLS, sanitizeHomeControls(listOf("|","bad")))
    }

    @Test fun phoneWidthWrapsWithoutChangingExplicitRows() {
        val items = DEFAULT_HOME_CONTROLS + "start" + "stop" + "lights" + "|" + "activity"
        assertEquals(listOf(4,2,1), homeRows(items, homeCapacity(280f)).map { it.size })
        assertEquals(listOf(6,1), homeRows(items, homeCapacity(360f)).map { it.size })
        assertEquals(1, homeCapacity(40f))
        assertEquals(7, homeCapacity(400f))
    }

    @Test fun insertionMovesAcrossRowsAndCollapsesEmptyRows() {
        val row = listOf("lock","unlock","|","stop")
        assertEquals(listOf("stop","lock","unlock"), moveHomeControl(row, "stop", 0))
        assertEquals(listOf("unlock","|","stop","lock"), moveHomeControl(row, "lock", 4))
        assertEquals(listOf("lock","start","unlock","|","stop"), moveHomeControl(row, "start", 1))
    }

    @Test fun explicitCommandsNeverToggle() {
        for (active in listOf(true, false)) {
            assertEquals(Remote.START, homeCommand("start", active, active))
            assertEquals(Remote.STOP, homeCommand("stop", active, active))
            assertEquals(Remote.CHARGE_START, homeCommand("charge_start", active, active))
            assertEquals(Remote.CHARGE_STOP, homeCommand("charge_stop", active, active))
            assertEquals(if (active) Remote.STOP else Remote.START, homeCommand("climate", active, active))
            assertEquals(if (active) Remote.CHARGE_STOP else Remote.CHARGE_START, homeCommand("charge", active, active))
        }
    }

    @Test fun adaptiveButtonsKeepTheirIdentityBesideDedicatedStops() {
        val pins = listOf("climate", "stop", "charge", "charge_stop")
        for (id in pins) assertEquals(id, homeIcon(id, true, pins))
        assertEquals("stop", homeIcon("climate", true, DEFAULT_HOME_CONTROLS))
        assertEquals("charge_stop", homeIcon("charge", true, listOf("charge")))
        assertEquals("Charge stop", homeTileLabel("charge_stop", 110f))
        assertEquals("Climate stop", homeTileLabel("stop", 110f))
    }

    @Test fun dragTargetsRemainAnchoredToTheDraftAcrossWrappedRows() {
        val draft = DEFAULT_HOME_CONTROLS + "|" + "stop" + "activity"
        val rows = homeRows(draft, 2)
        assertEquals(0, homeBoundary(draft, rows.first(), 0f))
        assertEquals(3, homeBoundary(draft, rows[1], 1f))
        assertEquals(4, homeBoundary(draft, rows.last(), 0f))
        assertEquals(5, homeBoundary(draft, rows.last(), .5f))
        assertEquals(draft.size, homeBoundary(draft, rows.last(), 1f))
        assertEquals(listOf("lock","unlock","climate","|","activity","|","stop"),
            appendHomeControl(draft, "stop", true))
        assertEquals(listOf("stop"), appendHomeControl(listOf("stop"), "stop", true))
    }

    @Test fun libraryDensityRespondsToScreenAndTextSize() {
        assertEquals(3, homeLibraryColumns(320f, 1f))
        assertEquals(4, homeLibraryColumns(400f, 1f))
        assertEquals(2, homeLibraryColumns(320f, 1.5f))
        assertEquals(6, homeLibraryColumns(900f, 1f))
    }

    @Test fun movingAcrossRowsKeepsSourceUntilRelease() {
        val draft = listOf("lock", "|", "unlock", "climate", "|", "lights", "horn")
        val rows = homeRows(draft, 4)
        val target = HomeDrop.Slot(2, homeBoundary(draft, rows[2], .5f))
        assertEquals(listOf("lock"), previewHomeRow(draft, rows[0], "lock", null))
        assertEquals(listOf("lights", "lock", "horn"), previewHomeRow(draft, rows[2], "lock", target))
        assertEquals(listOf("unlock","climate","|","lights","lock","horn"), applyHomeDrop(draft, "lock", target))
        assertEquals(draft, applyHomeDrop(draft, "lock", null))
        assertEquals(listOf("unlock","climate","|","lights","horn","|","lock"),
            applyHomeDrop(draft, "lock", HomeDrop.NewRow))
    }

    @Test fun everyDropPreservesAllExistingButtonsExactlyOnce() {
        val draft = listOf("lock","unlock","|","climate","stop","lights","|","horn")
        val pins = draft.filterNot { it == ROW_BREAK }
        for (capacity in 1..6) {
            val rows = homeRows(draft, capacity)
            for (id in pins + "activity") {
                val targets = rows.flatMapIndexed { index, row ->
                    (0..row.size).map { HomeDrop.Slot(index, homeBoundary(draft, row, it.toFloat() / row.size)) }
                }
                for (target in targets + HomeDrop.NewRow) {
                    val result = applyHomeDrop(draft, id, target)
                    assertEquals((pins + id).distinct().sorted(), result.filterNot { it == ROW_BREAK }.sorted())
                    assertEquals(result, normalizeRows(result))
                }
            }
        }
    }

    @Test fun edgeScrollAcceleratesSymmetricallyAndStopsOutside() {
        fun speed(y: Float) = homeEdgeSpeed(y, 180f, 78f)
        assertEquals(0f, speed(90f), 0f)
        assertEquals(0f, speed(-1f), 0f)
        assertEquals(0f, speed(181f), 0f)
        assertTrue(speed(0f) < speed(15f) && speed(15f) < 0f)
        assertEquals(-speed(15f), speed(165f), .001f)
    }
}
