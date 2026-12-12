package com.kbgardens

import com.kbgardens.data.model.Listing
import com.kbgardens.ui.invest.InvestFilter
import com.kbgardens.ui.invest.InvestViewModel
import com.kbgardens.ui.invest.InvestmentQuestionnaire
import com.kbgardens.ui.invest.InvestmentRecommender
import com.kbgardens.ui.invest.ListingFormState
import com.kbgardens.ui.invest.QuestionnaireFormState
import com.kbgardens.ui.settings.AppLanguage
import com.kbgardens.ui.settings.AppPreferencesViewModel
import com.kbgardens.ui.settings.AppThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Unit tests for Step 10 & Step 12: Urdu RTL & Dark Mode preferences,
 * InvestmentRecommender filtering/ranking/plain-language explanations,
 * listing/questionnaire/inquiry validation, and localized/Lottie resource checks.
 */
class UxPreferencesAndInvestTest {

    private fun resolveResFile(relativePath: String): File? {
        return listOf(
            File("src/main/res/$relativePath"),
            File("app/src/main/res/$relativePath")
        ).firstOrNull { it.exists() }
    }

    @Test
    fun preferencesResolution_handlesUrduRtlAndDarkModes() {
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromCode(null))
        assertEquals(AppLanguage.URDU, AppLanguage.fromCode("ur"))
        assertFalse(AppLanguage.ENGLISH.isRtl)
        assertTrue(AppLanguage.URDU.isRtl)

        assertEquals(AppThemeMode.SYSTEM, AppThemeMode.fromKey("unknown"))
        assertEquals(AppThemeMode.DARK, AppThemeMode.fromKey("dark"))
        assertTrue(AppPreferencesViewModel.resolveDarkTheme(AppThemeMode.DARK, isSystemDark = false))
        assertFalse(AppPreferencesViewModel.resolveDarkTheme(AppThemeMode.LIGHT, isSystemDark = true))
        assertTrue(AppPreferencesViewModel.resolveDarkTheme(AppThemeMode.SYSTEM, isSystemDark = true))
    }

    @Test
    fun investValidationAndFiltering_validateFieldsCorrectly() {
        val invalid = InvestViewModel.validateListingForm(
            ListingFormState(plotNumber = "", priceText = "-5")
        )
        assertNotNull(invalid.plotError)
        assertNotNull(invalid.priceError)

        val valid = InvestViewModel.validateListingForm(
            ListingFormState(plotNumber = "12", priceText = "6000000")
        )
        assertNull(valid.plotError)
        assertNull(valid.priceError)

        val badQuestionnaire = InvestViewModel.validateQuestionnaire(
            QuestionnaireFormState(budgetText = "-10", timelineText = "40")
        )
        assertNotNull(badQuestionnaire.budgetError)
        assertNotNull(badQuestionnaire.timelineError)

        val goodQuestionnaire = InvestViewModel.validateQuestionnaire(
            QuestionnaireFormState(budgetText = "6500000", goal = Listing.PURPOSE_LIVE, timelineText = "3")
        )
        assertNull(goodQuestionnaire.budgetError)
        assertNull(goodQuestionnaire.timelineError)

        assertNotNull(InvestViewModel.validateInquiryMessage("hi"))
        assertNull(InvestViewModel.validateInquiryMessage("Interested in Plot 4, please call."))

        val l1 = Listing("1", "st1_p1", "1", "St#1", "25x50 ft", 5.0, 5_000_000.0, Listing.TYPE_RESIDENTIAL, Listing.PURPOSE_LIVE, "", Listing.STATUS_AVAILABLE, 0.0, "Ready", "", true, 1L)
        val l2 = Listing("2", "st2_p1", "1", "St#2", "25x50 ft", 5.0, 6_000_000.0, Listing.TYPE_COMMERCIAL, Listing.PURPOSE_RENT, "24 months", Listing.STATUS_AVAILABLE, 30_000.0, "Ready", "", true, 2L)
        val l3 = Listing("3", "st3_p1", "1", "St#3", "25x50 ft", 5.0, 4_500_000.0, Listing.TYPE_RESIDENTIAL, Listing.PURPOSE_RESALE, "", Listing.STATUS_AVAILABLE, 0.0, "Possession", "", true, 3L)

        assertEquals(listOf(l2), InvestViewModel.filterListings(listOf(l1, l2, l3), InvestFilter.RENT))
        assertEquals(listOf(l3), InvestViewModel.filterListings(listOf(l1, l2, l3), InvestFilter.RESALE))
        assertTrue(InvestViewModel.filterListings(listOf(l1, l2, l3), InvestFilter.FOR_SALE_PLOTS).isEmpty())
    }

    @Test
    fun recommender_filtersBudgetAndUnavailable_ranksByGoalAndExplainsInPlainLanguage() {
        val overBudget = Listing(
            "over", "st1_p1", "1", "St#1", "25x50 ft", 5.0, 9_500_000.0,
            Listing.TYPE_RESIDENTIAL, Listing.PURPOSE_LIVE, "", Listing.STATUS_AVAILABLE,
            0.0, "Ready for Possession", "", true, 1L
        )
        val soldListing = Listing(
            "sold", "st1_p2", "2", "St#1", "25x50 ft", 5.0, 4_000_000.0,
            Listing.TYPE_RESIDENTIAL, Listing.PURPOSE_LIVE, "", Listing.STATUS_SOLD,
            0.0, "Ready for Possession", "", false, 2L
        )
        val resaleMatch = Listing(
            "resale", "st2_p3", "3", "St#2", "25x50 ft", 5.0, 4_800_000.0,
            Listing.TYPE_RESIDENTIAL, Listing.PURPOSE_RESALE, "12 monthly installments", Listing.STATUS_AVAILABLE,
            0.0, "Under Development", "", true, 3L
        )
        val bestLiveMatch = Listing(
            "live", "st3_p4", "4", "St#3", "25x50 ft", 5.0, 5_200_000.0,
            Listing.TYPE_RESIDENTIAL, Listing.PURPOSE_LIVE, "25% down, 24 monthly installments", Listing.STATUS_AVAILABLE,
            0.0, "Ready for Possession", "", true, 4L
        )

        val recommendations = InvestmentRecommender.recommend(
            listings = listOf(overBudget, soldListing, resaleMatch, bestLiveMatch),
            questionnaire = InvestmentQuestionnaire(
                maxBudgetPkr = 6_000_000.0,
                goal = Listing.PURPOSE_LIVE,
                timelineYears = 2
            )
        )

        assertEquals(2, recommendations.size)
        assertEquals("live", recommendations.first().listing.id)
        assertTrue(recommendations.first().explanation.contains("Matches your Live goal"))
        assertTrue(recommendations.first().explanation.contains("budget"))
        assertFalse(recommendations.first().explanation.contains("% yield", ignoreCase = true))
    }

    @Test
    fun urduStringsAndLottieAnimationResources_existAndContainRequiredLabels() {
        val lottieFile = resolveResFile("raw/payment_success.json")
        assertTrue("Expected res/raw/payment_success.json to exist", lottieFile != null && lottieFile.length() > 0L)

        val enStrings = resolveResFile("values/strings.xml")!!.readText()
        val urStrings = resolveResFile("values-ur/strings.xml")!!.readText()

        listOf(
            "nav_home",
            "nav_bills",
            "nav_complaints",
            "nav_map",
            "nav_invest",
            "payment_submitted_title",
            "not_financial_advice_title",
            "investment_planner_title"
        ).forEach { key ->
            assertTrue("Missing $key in values/strings.xml", enStrings.contains("name=\"$key\""))
            assertTrue("Missing $key in values-ur/strings.xml", urStrings.contains("name=\"$key\""))
        }
    }
}
