package org.opengenesis.core

import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class StatusTest {
    private val now = Instant.parse("2026-01-01T00:00:00Z")
    private val source = DemoSource(Scenario.NORMAL, now)
    private val a = source.vehicles().first()
    private val b = source.vehicles().last()
    private val session = Session().select(a)
    private val report = source.cachedStatus(a.id)!!

    @Test fun cachedReadsDoNotResetAge() {
        val later = now.plusSeconds(300)
        val result = session.refresh(source, later)
        assertEquals(later, result.retrieved)
        assertEquals(now, result.report!!.observed)
        assertFalse(result.report!!.freshAt(later))
        assertFalse(report.freshAt(now.minusSeconds(1)))
        assertTrue(report.freshAt(now))
    }

    @Test fun selectionIsExplicitAndIsolated() {
        assertNull(Session().refresh(source, now).report)
        val next = session.refresh(source, now).select(b)
        assertNull(next.report)
        assertEquals(false, next.refresh(source, now).report!!.locked)
        assertNull(source.cachedStatus("other"))
    }

    @Test fun obsoleteResponsesCannotRestoreOldState() {
        val read = session.request()!!
        for (next in listOf(session.select(null), session.select(b), session.select(b).select(a))) {
            assertEquals(next, next.receive(read, report, now))
        }
        assertNull(session.receive(read, source.cachedStatus(b.id), now).report)
    }

    @Test fun missingValuesStayUnknown() {
        val value = DemoSource(Scenario.PARTIAL, now).cachedStatus(a.id)!!
        assertNull(value.locked)
        assertNull(value.climateOn)
        assertNull(value.rangeMiles)
        assertFalse(value.freshAt(now))
    }

    @Test fun staleAndUnavailable() {
        assertFalse(DemoSource(Scenario.STALE, now).cachedStatus(a.id)!!.freshAt(now))
        for (mode in listOf(Scenario.LIMITED, Scenario.OFFLINE, Scenario.EMPTY, Scenario.EXPIRED)) {
            assertNull(session.refresh(DemoSource(mode, now), now).report)
        }
    }
}
