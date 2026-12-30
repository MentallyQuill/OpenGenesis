package org.opengenesis.core

import org.junit.Assert.*
import org.junit.Test
import org.opengenesis.core.OwnerAccess.Source.*

class OwnerAccessTest {
    @Test fun authorizedCommandsAreBoundToTheirSourceAndDeviceState() {
        val commands = mapOf(
            WIDGET to listOf("LOCK", "CLIMATE_TOGGLE", "WARMUP_PRESET"),
            NOTIFICATION to listOf("LOCK_NOW", "EXTEND", "STOP_CLIMATE", "STOP_CHARGE", "IGNORE_DOORS", "IGNORE_OPENINGS"),
            AUTOMATION to listOf(null)
        )
        for ((source, valid) in commands) {
            for (cmd in commands.values.flatten() + listOf("UNLOCK", "LOCATE", "", "UNKNOWN")) {
                for (unlocked in listOf(false, true)) {
                    fun allowed(registered: Boolean = true, saved: Boolean = true, biometric: Boolean = true) =
                        OwnerAccess.allows(registered, saved, unlocked, source, cmd, biometric)
                    assertEquals(cmd in valid && (unlocked || source == AUTOMATION), allowed())
                    if (source == WIDGET) assertFalse(allowed(biometric = false))
                    assertFalse(allowed(registered = false))
                    assertFalse(allowed(saved = false))
                }
            }
        }
    }

    @Test fun biometricCommandsRejectLockedPhonesFallbackCancellationAndTimeout() {
        assertTrue(OwnerAccess.acceptsBiometric(true, true, 99, 100))
        assertFalse(OwnerAccess.acceptsBiometric(false, true, 99, 100))
        assertFalse(OwnerAccess.acceptsBiometric(true, false, 99, 100))
        assertFalse(OwnerAccess.acceptsBiometric(true, true, 100, 100))
    }

    @Test fun widgetApprovalIsSingleUseShortLivedAndBoundToTheExactTap() {
        val approvals = WidgetApproval()
        fun issue() = approvals.issue("car", 7, "LOCK", 100)
        fun use(token: String?, car: String = "car", id: Int = 7, action: String = "LOCK", now: Long = 101) =
            approvals.consume(token, car, id, action, now)
        val first = issue()
        assertFalse(use(null))
        assertFalse(use("unknown"))
        assertTrue(use(first))
        assertFalse(use(first))
        assertFalse(use(issue(), car = "other"))
        assertFalse(use(issue(), id = 8))
        assertFalse(use(issue(), action = "CLIMATE_TOGGLE"))
        assertFalse(use(issue(), now = 5100))
        val stale = issue()
        issue()
        assertFalse(use(stale))
    }
}
