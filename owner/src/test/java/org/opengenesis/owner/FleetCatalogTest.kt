package org.opengenesis.owner

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FleetCatalogTest {
    private val catalog = FleetCatalog(
        listOf(
            "H13\tNEXO\t2019\t2025",
            "H31\tNEXO (second generation)\t0\t0",
            "H17\tSanta Fe Sport\t2017\t2018",
            "H18\tSanta Fe XL\t2017\t2019",
            "H19\tSanta Fe\t2019\t2023",
            "K06\tK4 Sedan\t2025\t2026",
            "K07\tK4 Hatchback\t2026\t2026",
            "K14\tRio Sedan\t2021\t2023",
            "K15\tRio 5-Door\t2021\t2023",
            "K29\tEV4\t0\t0"
        ),
        listOf(
            "H13\t2023\tALL\tWhite Pearl\tECECE4\t1",
            "H13\t2024\tALL\tWhite Pearl\tECECE4\t1"
        )
    )

    private fun profile(make: String, model: String, year: Int, drive: Drive = Drive.GAS) =
        CustomProfile(make, model, year, drive, "Unknown", "Unknown", "")

    private fun shippedDirectory(): File {
        val candidates = listOf(
            File("src/main/assets/fleet"),
            File("../owner/src/main/assets/fleet"),
            File("owner/src/main/assets/fleet")
        )
        return candidates.firstOrNull { File(it, "models.tsv").isFile }
            ?: error("Fleet catalog assets were not found")
    }

    @Test fun generationAndUndatedEntriesDoNotHideTheKnownModelYear() {
        assertEquals("H13", catalog.model(profile("Hyundai", "NEXO", 2024))?.id)
        assertEquals("H31", catalog.model(profile("Hyundai", "NEXO (second generation)", 2024))?.id)
        assertEquals("H31", catalog.model(profile("Hyundai", "NEXO", 2027))?.id)
        assertEquals("K29", catalog.model(profile("Kia", "EV4", 2027))?.id)
        assertTrue(catalog.palette(profile("Kia", "EV4", 2027)).isEmpty())
    }

    @Test fun ambiguousBodyStylesRequireAnExplicitSelection() {
        assertNull(catalog.model(profile("Kia", "K4", 2026)))
        assertEquals("K06", catalog.model(profile("Kia", "K4 Sedan", 2026))?.id)
        assertEquals("K07", catalog.model(profile("Kia", "K4 Hatchback", 2026))?.id)
        assertNull(catalog.model(profile("Kia", "Rio", 2023)))
        assertEquals("K14", catalog.model(profile("Kia", "Rio Sedan", 2023))?.id)
        assertEquals("K15", catalog.model(profile("Kia", "Rio 5-Door", 2023))?.id)
        assertNull(catalog.model(profile("Hyundai", "Santa Fe", 2018)))
        assertEquals("H18", catalog.model(profile("Hyundai", "Santa Fe XL", 2018))?.id)
        assertEquals("H19", catalog.model(profile("Hyundai", "Santa Fe", 2019))?.id)
    }

    @Test fun paintLookupUsesTheSelectedGenerationAndYear() {
        val selected = catalog.model(profile("Hyundai", "NEXO", 2024))!!
        val paintProfile = profile("Hyundai", "NEXO", 2024).copy(color = "White Pearl")
        assertEquals(selected, catalog.model(paintProfile))
        assertEquals("White Pearl", catalog.selected(paintProfile)?.name)
        assertTrue(catalog.selected(paintProfile)?.manufacturerListed == true)
        assertTrue(catalog.palette(profile("Hyundai", "NEXO", 2025)).isEmpty())
    }

    @Test fun customHexColorOverridesTheCatalogPaint() {
        val custom = profile("Hyundai", "NEXO", 2024).copy(color = "#12aBef")
        assertNull(catalog.selected(custom))
        assertEquals(0xFF12ABEF.toInt(), catalog.colorArgb(custom))
        assertEquals(0xFFECECE4.toInt(), catalog.colorArgb(custom.copy(color = "White Pearl")))
        assertNull(catalog.colorArgb(custom.copy(color = "Midnight custom")))
    }

    @Test fun trimSuffixesResolveWithoutOverridingExactModels() {
        for (trim in listOf("SX", "EX", "GT", "Touring", "Limited")) {
            assertEquals("H13", catalog.model(profile("Hyundai", "NEXO $trim", 2024))?.id)
        }
    }

    @Test fun shippedProfilesResolveAcrossTheirPlanningYears() {
        val directory = shippedDirectory()
        val shipped = FleetCatalog(
            File(directory, "models.tsv").readLines(Charsets.UTF_8),
            File(directory, "paints.tsv").readLines(Charsets.UTF_8)
        )
        for (model in shipped.profiles.filterNot { it.undated }) {
            assertTrue(File(directory, "${model.id}_highlights.png").isFile)
            assertTrue(File(directory, "${model.id}_illumination.png").isFile)
            for (year in model.first..model.last) {
                val selected = shipped.model(profile(model.make, model.name, year))
                assertEquals("${model.id} · $year", model.id, selected?.id)
            }
        }
    }

    @Test fun powertrainsAreSpecificToModelAndYear() {
        val directory = shippedDirectory()
        val catalog = FleetCatalog(
            File(directory, "models.tsv").readLines(Charsets.UTF_8),
            File(directory, "paints.tsv").readLines(Charsets.UTF_8),
            File(directory, "powertrains.tsv").readLines(Charsets.UTF_8)
        )
        val sonata = catalog.profiles.first { it.id == "H22" }
        assertEquals(listOf(Drive.GAS, Drive.HEV), catalog.powertrains(sonata, 2025))
        val niro = catalog.profiles.first { it.id == "K12" }
        assertEquals(listOf(Drive.HEV, Drive.PHEV, Drive.EV), catalog.powertrains(niro, 2025))
        val ev6 = catalog.profiles.first { it.id == "K03" }
        assertEquals(listOf(Drive.EV), catalog.powertrains(ev6, 2025))
        val nexo = catalog.profiles.first { it.id == "H31" }
        assertEquals(listOf(Drive.FCEV), catalog.powertrains(nexo, 2025))
    }

    @Test fun duplicateModelNamesResolveTheGenerationForTheSelectedYear() {
        val directory = shippedDirectory()
        val catalog = FleetCatalog(
            File(directory, "models.tsv").readLines(Charsets.UTF_8),
            File(directory, "paints.tsv").readLines(Charsets.UTF_8),
            File(directory, "powertrains.tsv").readLines(Charsets.UTF_8)
        )
        assertEquals("K11", catalog.modelForNameYear("Kia", "Niro", 2020)?.id)
        assertEquals("K12", catalog.modelForNameYear("Kia", "Niro", 2025)?.id)
        assertEquals("H21", catalog.modelForNameYear("Hyundai", "Sonata", 2018)?.id)
        assertEquals("H22", catalog.modelForNameYear("Hyundai", "Sonata", 2025)?.id)
    }

    @Test fun choicesFollowTheSelectedYearAndNeverGuessBetweenAlternatives() {
        val directory = shippedDirectory()
        val fleet = FleetCatalog(File(directory, "models.tsv").readLines(), emptyList(),
            File(directory, "powertrains.tsv").readLines())
        fun choices(year: Int) = fleet.powertrains(fleet.modelForNameYear("Kia", "Carnival", year), year)
        assertEquals(Drive.GAS, resolvePowertrain(choices(2024), Drive.UNKNOWN))
        assertEquals(Drive.UNKNOWN, resolvePowertrain(choices(2025), Drive.UNKNOWN))
        assertEquals(Drive.UNKNOWN, resolvePowertrain(choices(2025), Drive.EV))
        assertEquals(Drive.HEV, resolvePowertrain(choices(2025), Drive.HEV))
        assertEquals(null, fleet.modelForNameYear("Kia", "Niro", 2016))
        assertEquals("H19", fleet.modelForNameYear("Hyundai", "Santa Fe", 2023)?.id)
        assertEquals("H20", fleet.modelForNameYear("Hyundai", "Santa Fe", 2024)?.id)
    }

    @Test fun malformedPowertrainRowsAreIgnored() {
        val model = FleetModel("H22", "Sonata", 2020, 2026)
        val catalog = FleetCatalog(emptyList(), emptyList(), listOf(
            "invalid", "H22\tnot-a-year\tGAS", "H22\t2025\tNOT_A_DRIVE", "H22\t2025\tGAS,HEV"
        ))
        assertEquals(listOf(Drive.GAS, Drive.HEV), catalog.powertrains(model, 2025))
    }
}
