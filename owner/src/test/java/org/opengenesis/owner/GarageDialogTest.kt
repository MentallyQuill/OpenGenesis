package org.opengenesis.owner

import org.junit.Assert.assertEquals
import org.junit.Test

class GarageDialogTest {
    @Test fun accountsForDialogOriginAndVisibleBottom() {
        assertEquals(100, garageBottomOverlap(65, 1280, 1245))
        assertEquals(35, garageBottomOverlap(0, 1280, 1245))
        assertEquals(0, garageBottomOverlap(65, 1180, 1245))
        assertEquals(0, garageBottomOverlap(0, 800, 1245))
        assertEquals(480, garageBottomOverlap(0, 1280, 800))
        assertEquals(0, garageBottomOverlap(0, 1280, 0))
    }
}
