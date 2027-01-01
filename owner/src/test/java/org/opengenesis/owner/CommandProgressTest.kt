package org.opengenesis.owner

import androidx.compose.ui.graphics.toArgb
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test
import org.opengenesis.core.*

class CommandProgressTest {
    private val idle = Dashboard(
        Vehicle("car", "Car"), Report("car", null, null, null, null, null),
        Controls(ev = true, climate = true, generation = 2, heat = emptyList())
    )

    @Test fun deliveryFeedbackEndsWithDoorVerification() {
        for (action in listOf(Remote.LOCK, Remote.UNLOCK)) {
            val pending = idle.copy(pendingAction = action, busy = "Confirming…")
            assertNull(pending.doorDelivery)
            val delivered = pending.copy(confirmation = "Delivered · Checking status…")
            assertEquals(delivered.confirmation, delivered.progressMessage())
            assertNotNull(delivered.doorDelivery)
            assertNull(delivered.copy(pendingAction = null).doorDelivery)
        }
    }

    @Test fun pollingKeepsTheActionNameUntilCompletion() {
        val pending = idle.copy(busy = "Starting…", pendingAction = Remote.START)
        assertEquals("Climate activation in progress", pending.progressMessage())
        assertEquals(pending.progressMessage(), pending.copy(busy = "Confirming… (2/6)").progressMessage())
        assertNull(pending.applyProgress(idle.copy(notice = "Failed")).progressMessage())
        assertEquals("Vehicle sync in progress", idle.copy(busy = "Syncing…", syncing = true).progressMessage())
    }

    @Test fun pendingHistoryBlocksExecutionButAllowsFeedback() {
        val now = Instant.now()
        val request = Request(Remote.START, idle.climate, idle.report, now, true, Delivery.PENDING)
        val pending = idle.copy(history = listOf(request), busy = "Confirming…", pendingAction = Remote.START)
        assertTrue(Remote.START in pending.blocked(now))
        assertFalse(Remote.START in pending.disabledButtons(now))
        assertTrue(Remote.START in pending.copy(busy = null, pendingAction = null).disabledButtons(now))
    }

    @Test fun completionPreservesEditsAndDoesNotReopenLocation() {
        val submitted = idle.copy(activePresetId = "old", locationUntilMs = 100)
        val edited = idle.copy(busy = "Confirming…", pendingAction = Remote.START,
            climate = idle.climate.copy(temperature = 78))
        val result = edited.applyProgress(submitted.copy(notice = "Confirmed"))
        assertEquals(78, result.climate.temperature)
        assertNull(result.activePresetId)
        assertEquals(0L, result.locationUntilMs)
        assertEquals("Confirmed", result.notice)
        assertNull(result.busy)
    }

    @Test fun freshnessUsesObservationTimeAndNeverShowsZeroMinutes() {
        val now = Instant.parse("2027-01-01T12:00:00Z")
        fun age(seconds: Long) = idle.copy(report = idle.report.copy(observed = now.minusSeconds(seconds))).freshness(now)
        assertEquals("Status unavailable", idle.freshness(now))
        assertEquals("Just now · Cached", age(59))
        assertEquals("1m ago · Cached", age(60))
        assertEquals("59m ago · Cached", age(3599))
        assertEquals("1h ago · Stale", age(3600))
        assertEquals("Check vehicle time", age(-120))
    }

    @Test fun waitingTracksSubmissionAcrossPolls() {
        val start = Instant.now()
        val pending = idle.copy(pendingAction = Remote.LOCK, busy = "Locking", commandStarted = start)
        assertFalse(pending.waiting(start.plusSeconds(14)))
        assertTrue(pending.copy(busy = "Confirming").waiting(start.plusSeconds(15)))
        assertFalse(idle.waiting(start.plusSeconds(20)))
        assertEquals("Doors locked", Remote.LOCK.confirmation(null))
        assertEquals("Morning preset started", Remote.START.confirmation("Morning"))
    }

    @Test fun feedbackUsesTheSelectedAccentAcrossAppearanceModes() {
        for (preset in ACCENT_PRESETS) for (fill in FillStyle.entries) for (motion in MotionMode.entries) {
            val theme = AppearanceSettings(accentArgb = preset.color.toArgb(), fillStyle = fill, motionMode = motion)
            assertEquals(preset.color, theme.accent)
            assertNotEquals(theme.accent, theme.accentForeground)
            assertEquals(1f, theme.accent.alpha)
        }
    }

    @Test fun manualClimateRoundTripsAndRespectsEquipmentChanges() {
        val saved = Climate(temperature = 74, seats = listOf(8, 2, 2, 2), defrost = true,
            steeringWheelHeat = true, rearMirrorDefrost = true, extended = true)
        val restored = Climate.restore(saved.encode(), List(4) { listOf(6, 7, 8) })!!
        assertEquals(saved, restored)
        val restricted = restored.sanitizeFor(idle.controls.copy(steeringWheel = false, rearMirror = false))
        assertEquals(List(4) { 2 }, restricted.seats)
        assertFalse(restricted.steeringWheelHeat)
        assertFalse(restricted.rearMirrorDefrost)
        assertEquals(74, restricted.temperature)
    }
}
