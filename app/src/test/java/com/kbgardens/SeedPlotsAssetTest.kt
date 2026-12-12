package com.kbgardens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Verifies the bundled {@code assets/seed_plots.json} seed file covers
 * streets St#1 through St#11 with 25x50 ft sample plots.
 */
class SeedPlotsAssetTest {

    @Test
    fun seedPlotsJson_containsAllElevenStreetsWith25x50Dimensions() {
        val candidates = listOf(
            File("src/main/assets/seed_plots.json"),
            File("app/src/main/assets/seed_plots.json")
        )
        val seedFile = candidates.firstOrNull { it.exists() }
        assertTrue("Expected seed_plots.json to exist", seedFile != null)

        val content = seedFile!!.readText()
        for (streetIndex in 1..11) {
            assertTrue(
                "Missing street St#$streetIndex in seed_plots.json",
                content.contains("\"street\":\"St#$streetIndex\"")
            )
        }

        val dimensionMatches = Regex("\"dimensions\":\"25x50 ft\"").findAll(content).count()
        assertEquals(44, dimensionMatches)
    }
}
