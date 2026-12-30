package org.opengenesis.core

import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class OwnerFlowTest {
    private val time = Instant.EPOCH
    private val source = DemoSource(Scenario.NORMAL, time)
    private val selected = Session().select(source.vehicles().first())
    private fun flow(mode: Scenario) = OwnerFlow(DemoSignIn(mode), source)

    @Test fun cancellationDiscardsChallenge() {
        val owner = flow(Scenario.NORMAL)
        owner.begin()
        assertEquals(Stage.VERIFY, owner.stage)
        assertTrue(owner.vehicles().isEmpty())
        owner.signOut()
        owner.verify()
        assertEquals(Stage.SIGNED_OUT, owner.stage)
        assertNull(owner.refresh(selected, time).report)
    }

    @Test fun signOutClearsAccess() {
        val owner = flow(Scenario.NORMAL)
        owner.begin()
        owner.verify()
        assertEquals(2, owner.vehicles().size)
        val result = owner.refresh(selected, time)
        assertEquals(76, result.report!!.battery)
        owner.signOut()
        assertTrue(owner.vehicles().isEmpty())
        assertNull(owner.refresh(result, time).report)
    }

    @Test fun limitedAndExpiredNeverReachDiscovery() {
        for ((mode, expected) in listOf(Scenario.LIMITED to Stage.LIMITED, Scenario.EXPIRED to Stage.EXPIRED)) {
            val owner = flow(mode)
            owner.begin()
            owner.verify()
            owner.begin()
            assertEquals(expected, owner.stage)
            assertTrue(owner.vehicles().isEmpty())
            assertNull(owner.refresh(selected, time).report)
        }
    }
}
