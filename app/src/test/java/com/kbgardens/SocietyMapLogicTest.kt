package com.kbgardens

import com.kbgardens.data.model.Plot
import com.kbgardens.ui.map.MapFilterMode
import com.kbgardens.ui.map.SocietyMapViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Unit tests for Society Map assets (society_map.png & society_map_markers.json),
 * AVAILABLE_FOR_SALE status helpers, resident/admin plot visibility filtering, and plot search.
 */
class SocietyMapLogicTest {

    private fun resolveAssetFile(name: String): File? {
        return listOf(
            File("src/main/assets/$name"),
            File("app/src/main/assets/$name")
        ).firstOrNull { it.exists() }
    }

    @Test
    fun societyMapAssets_existWithAllSevenAmenitiesAndAllPlotCoordinates() {
        val mapImage = resolveAssetFile("society_map.png")
        assertTrue("Expected assets/society_map.png to exist", mapImage != null && mapImage.length() > 0L)

        val markersJson = resolveAssetFile("society_map_markers.json")
        assertTrue("Expected assets/society_map_markers.json to exist", markersJson != null)

        val content = markersJson!!.readText()
        val requiredAmenities = listOf(
            "masjid",
            "school",
            "dispensary",
            "gym",
            "library",
            "commercial_parking",
            "main_gate"
        )
        requiredAmenities.forEach { amenityId ->
            assertTrue(
                "Missing amenity $amenityId in society_map_markers.json",
                content.contains("\"id\": \"$amenityId\"")
            )
        }

        for (street in 1..11) {
            for (plot in 1..4) {
                val plotId = "st${street}_p$plot"
                assertTrue(
                    "Missing plot coordinate for $plotId in society_map_markers.json",
                    content.contains("\"plotId\": \"$plotId\"")
                )
            }
        }
    }

    @Test
    fun isPlotForSale_matchesAvailableForSaleAndLegacyForSale() {
        val availablePlot = Plot("st1_p4", "4", "St#1", "25x50 ft", 5.0, Plot.STATUS_AVAILABLE_FOR_SALE, null, null)
        val legacyForSale = Plot("st2_p4", "4", "St#2", "25x50 ft", 5.0, Plot.STATUS_FOR_SALE, null, null)
        val vacantPlot = Plot("st1_p1", "1", "St#1", "25x50 ft", 5.0, Plot.STATUS_VACANT, null, null)
        val occupiedPlot = Plot("st1_p2", "2", "St#1", "25x50 ft", 5.0, Plot.STATUS_OCCUPIED, "u1", "Ali")

        assertTrue(SocietyMapViewModel.isPlotForSale(availablePlot))
        assertTrue(SocietyMapViewModel.isPlotForSale(legacyForSale))
        assertFalse(SocietyMapViewModel.isPlotForSale(vacantPlot))
        assertFalse(SocietyMapViewModel.isPlotForSale(occupiedPlot))
    }

    @Test
    fun visiblePlotsOnMap_highlightsForSaleAndOwnPlotForResidents_andAllForAdmins() {
        val ownOccupied = Plot("st1_p1", "1", "St#1", "25x50 ft", 5.0, Plot.STATUS_OCCUPIED, "u1", "Ali")
        val otherOccupied = Plot("st1_p2", "2", "St#1", "25x50 ft", 5.0, Plot.STATUS_OCCUPIED, "u2", "Sara")
        val vacant = Plot("st1_p3", "3", "St#1", "25x50 ft", 5.0, Plot.STATUS_VACANT, null, null)
        val forSale = Plot("st1_p4", "4", "St#1", "25x50 ft", 5.0, Plot.STATUS_AVAILABLE_FOR_SALE, null, null)
        val all = listOf(ownOccupied, otherOccupied, vacant, forSale)

        val residentAll = SocietyMapViewModel.visiblePlotsOnMap(
            plots = all,
            isAdmin = false,
            residentPlotId = "st1_p1",
            filterMode = MapFilterMode.ALL
        )
        assertEquals(listOf(ownOccupied, forSale), residentAll)

        val residentForSaleOnly = SocietyMapViewModel.visiblePlotsOnMap(
            plots = all,
            isAdmin = false,
            residentPlotId = "st1_p1",
            filterMode = MapFilterMode.FOR_SALE_ONLY
        )
        assertEquals(listOf(forSale), residentForSaleOnly)

        val amenitiesOnly = SocietyMapViewModel.visiblePlotsOnMap(
            plots = all,
            isAdmin = true,
            residentPlotId = null,
            filterMode = MapFilterMode.AMENITIES_ONLY
        )
        assertTrue(amenitiesOnly.isEmpty())

        val adminAll = SocietyMapViewModel.visiblePlotsOnMap(
            plots = all,
            isAdmin = true,
            residentPlotId = null,
            filterMode = MapFilterMode.ALL
        )
        assertEquals(4, adminAll.size)
    }

    @Test
    fun filterManageablePlots_filtersByStreetPlotNumberAndStatus() {
        val p1 = Plot("st1_p1", "1", "St#1", "25x50 ft", 5.0, Plot.STATUS_VACANT, null, null)
        val p2 = Plot("st9_p4", "4", "St#9", "25x50 ft", 5.0, Plot.STATUS_AVAILABLE_FOR_SALE, null, null)

        assertEquals(listOf(p2), SocietyMapViewModel.filterManageablePlots(listOf(p1, p2), "st#9"))
        assertEquals(listOf(p2), SocietyMapViewModel.filterManageablePlots(listOf(p1, p2), "AVAILABLE_FOR_SALE"))
        assertEquals(listOf(p1), SocietyMapViewModel.filterManageablePlots(listOf(p1, p2), "st1_p1"))
    }
}
