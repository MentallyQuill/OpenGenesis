package org.opengenesis.owner

import org.junit.Assert.*
import org.junit.Test

class SessionGraceTest {
    @Test fun briefSwitchesKeepTheSessionAndEachReturnResetsTheTimer() {
        val grace = SessionGrace()
        grace.background(100)
        assertFalse(grace.expired(300_099))
        grace.clear()
        assertFalse(grace.expired(900_000))
        grace.background(900_000)
        assertFalse(grace.expired(900_010))
        assertTrue(grace.expired(1_200_000))
    }

    @Test fun repeatedStopsDoNotExtendTimeoutAndDelayedCallbacksAreSafe() {
        val grace = SessionGrace()
        grace.background(100)
        grace.background(20_000)
        assertTrue(grace.expired(300_100))
        assertTrue(grace.expired(4_000_000))
        assertTrue(grace.expired(99))
    }
}
