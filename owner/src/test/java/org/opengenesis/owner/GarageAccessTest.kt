package org.opengenesis.owner

import org.junit.Assert.*
import org.junit.Test

class GarageAccessTest {
    private val creds = SavedCredentials("same@example.invalid", "sample", "", provider = Service.KIA)
    private val access = GarageAccess(creds.accountId, Service.KIA, true, false, false, "first")

    @Test fun primarySurvivesSecondaryLoginAndRotatesOnDisconnect() {
        val other = creds.copy(provider = Service.HYUNDAI)
        assertSame(creds, primaryForFleet(creds, other.accountId, other) { error("Unexpected fallback") })
        assertSame(creds, primaryForFleet(creds, other.accountId, null) { error("Unexpected fallback") })
        val rotated = creds.copy(token = "new")
        assertSame(rotated, primaryForFleet(creds, creds.accountId, rotated) { null })
        assertSame(other, primaryForFleet(creds, creds.accountId, null) { other })
        assertNull(primaryForFleet(creds, creds.accountId, null) { creds })
        assertNull(primaryForFleet(creds, creds.accountId, null) { null })
    }

    @Test fun widgetNavigationRequiresTheSameVisibleAccountAndCurrentEnrollment() {
        val first = org.opengenesis.core.Vehicle("one", "Shared car")
        val second = first.copy(id = "two")
        val request = GarageDestination(second.id, "first")
        assertSame(second, request.resolve(listOf(first, second)) { access })
        assertNull(request.resolve(listOf(first)) { access })
        assertNull(request.resolve(listOf(second)) { access.copy(generation = "replacement") })
        assertNull(request.resolve(listOf(second)) { access.copy(retired = true) })
    }

    @Test fun credentialsMustMatchBothAccountAndService() {
        assertTrue(access.accepts(creds))
        assertFalse(access.accepts(creds.copy(email = "other@example.invalid")))
        assertFalse(access.accepts(creds.copy(provider = Service.HYUNDAI)))
        assertFalse(access.copy(service = Service.GENESIS).accepts(creds))
        assertFalse(access.copy(service = null).accepts(creds))
    }

    @Test fun removedAndRetiredScopesDenyForegroundAndBackgroundAccess() {
        for (blocked in listOf(access.copy(registered = false), access.copy(hidden = true),
            access.copy(retired = true), access.copy(account = ""))) {
            assertFalse(blocked.accepts(creds))
            assertFalse(blocked.acceptsWork("first"))
        }
    }

    @Test fun queuedWorkCannotSurviveDisconnectAndReEnrollment() {
        assertTrue(access.acceptsWork("first"))
        assertFalse(access.acceptsWork(null))
        val reconnected = access.copy(generation = "second")
        assertFalse(reconnected.acceptsWork("first"))
        assertTrue(reconnected.acceptsWork("second"))
    }
}
