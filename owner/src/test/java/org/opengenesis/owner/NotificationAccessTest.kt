package org.opengenesis.owner

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationAccessTest {
    @Test fun offerOnceWhileAndroidCanAsk() {
        val fresh = NotificationAccess(allowed = false, updatesAllowed = false, canAsk = true)
        assertTrue(fresh.showIntro)
        assertFalse(fresh.updateChannelBlocked)
        assertFalse(fresh.copy(introduced = true).showIntro)
        assertFalse(fresh.copy(canAsk = false).showIntro)
    }

    @Test fun updateChannelDoesNotTriggerAppPermissionPrompt() {
        val access = NotificationAccess(allowed = true, updatesAllowed = false)
        assertTrue(access.updateChannelBlocked)
        assertFalse(access.showIntro)
        assertFalse(access.copy(updatesAllowed = true).updateChannelBlocked)
    }
}
