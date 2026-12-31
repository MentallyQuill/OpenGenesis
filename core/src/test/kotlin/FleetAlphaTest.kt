package org.opengenesis.core

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class FleetAlphaTest {
    @Test fun fleetLayersHaveTransparentBordersAndVisibleArtwork() {
        val layers = listOf(File("../owner/src/main/assets/fleet"), File("owner/src/main/assets/fleet")).first { it.isDirectory }.listFiles()!!.filter { it.extension == "png" }
        assertTrue(layers.isNotEmpty())
        for (file in layers) {
            val image = javax.imageio.ImageIO.read(file)
            assertTrue(file.name, image.colorModel.hasAlpha())
            val w = image.width
            val h = image.height
            fun transparent(x: Int, y: Int) = image.getRGB(x, y) ushr 24 == 0
            assertTrue(file.name, (0 until w).all { transparent(it, 0) && transparent(it, h - 1) })
            assertTrue(file.name, (0 until h).all { transparent(0, it) && transparent(w - 1, it) })
            assertTrue(file.name, (0 until h).any { y -> (0 until w).any { !transparent(it, y) } })
        }
    }
}
