package com.kbgardens.ui.invest

import com.kbgardens.data.model.Listing
import com.kbgardens.ui.bills.BillFormatters

/**
 * Resident questionnaire inputs for filtering and ranking society listings.
 */
data class InvestmentQuestionnaire(
    val maxBudgetPkr: Double? = null,
    val goal: String = Listing.PURPOSE_LIVE,
    val timelineYears: Int = 3,
    val propertyTypeFilter: String? = null
)

/**
 * Ranked listing recommendation paired with transparent, plain-language reasons
 * derived solely from admin-entered listing fields (no invented returns).
 */
data class RecommendedListing(
    val listing: Listing,
    val score: Int,
    val matchReasons: List<String>,
    val explanation: String
)

/**
 * Pure-Kotlin recommender that filters and ranks admin-entered listings against
 * the resident's budget, goal (LIVE / RENT / RESALE), and timeline in years.
 */
object InvestmentRecommender {

    fun recommend(
        listings: List<Listing>,
        questionnaire: InvestmentQuestionnaire
    ): List<RecommendedListing> {
        val timeline = questionnaire.timelineYears.coerceIn(1, 25)
        val maxBudget = questionnaire.maxBudgetPkr?.takeIf { it > 0.0 }

        return listings
            .asSequence()
            .filter { isListingAvailable(it) }
            .filter { listing ->
                maxBudget == null || listing.pricePkr <= maxBudget
            }
            .filter { listing ->
                questionnaire.propertyTypeFilter.isNullOrBlank() ||
                    resolvePropertyType(listing).equals(questionnaire.propertyTypeFilter, ignoreCase = true)
            }
            .map { listing ->
                scoreAndExplain(listing, questionnaire.copy(timelineYears = timeline), maxBudget)
            }
            .sortedWith(
                compareByDescending<RecommendedListing> { it.score }
                    .thenBy { it.listing.pricePkr }
                    .thenByDescending { it.listing.createdAt }
            )
            .toList()
    }

    private fun scoreAndExplain(
        listing: Listing,
        questionnaire: InvestmentQuestionnaire,
        maxBudget: Double?
    ): RecommendedListing {
        var score = 0
        val reasons = mutableListOf<String>()
        val propertyType = resolvePropertyType(listing)

        // 1. Goal alignment (LIVE / RENT / RESALE)
        if (listing.purpose.equals(questionnaire.goal, ignoreCase = true)) {
            score += 50
            reasons += "Matches your ${goalLabel(questionnaire.goal)} goal"
        } else {
            score += 10
            reasons += "Listed for ${goalLabel(listing.purpose)} (shown alongside your ${goalLabel(questionnaire.goal)} preference)"
        }

        // 2. Budget headroom
        if (maxBudget != null) {
            val headroom = (maxBudget - listing.pricePkr).coerceAtLeast(0.0)
            val utilization = listing.pricePkr / maxBudget
            score += if (utilization <= 0.90) 25 else 18
            reasons += if (headroom >= 1.0) {
                "Priced at ${BillFormatters.formatPkr(listing.pricePkr)}, which is ${BillFormatters.formatPkr(headroom)} under your ${BillFormatters.formatPkr(maxBudget)} budget"
            } else {
                "Matches your ${BillFormatters.formatPkr(maxBudget)} budget"
            }
        } else {
            reasons += "Admin-listed price: ${BillFormatters.formatPkr(listing.pricePkr)}"
        }

        // 3. Timeline alignment against possession status and installment terms
        val possession = listing.possessionStatus?.trim().orEmpty()
        val installments = listing.installmentTerms?.trim().orEmpty()
        val isReadyPossession = possession.contains("ready", ignoreCase = true) ||
            possession.contains("immediate", ignoreCase = true)

        if (questionnaire.timelineYears <= 2) {
            if (isReadyPossession) {
                score += 20
                reasons += "Admin-listed possession ($possession) suits your ${questionnaire.timelineYears}-year timeline"
            } else if (installments.isNotEmpty()) {
                score += 10
                reasons += "Includes installment terms: $installments"
            }
        } else {
            if (installments.isNotEmpty()) {
                score += 20
                reasons += "Installment terms ($installments) align with your ${questionnaire.timelineYears}-year timeline"
            } else if (isReadyPossession) {
                score += 12
                reasons += "Ready possession ($possession) fits within your ${questionnaire.timelineYears}-year horizon"
            }
        }

        // 4. Residential/Commercial & admin-entered rental metadata alignment
        if (questionnaire.goal == Listing.PURPOSE_LIVE && propertyType == Listing.TYPE_RESIDENTIAL) {
            score += 10
            reasons += "Residential plot suited for building a home"
        } else if (questionnaire.goal == Listing.PURPOSE_RENT && propertyType == Listing.TYPE_COMMERCIAL) {
            score += 10
            reasons += "Commercial property category"
        }

        if (questionnaire.goal == Listing.PURPOSE_RENT && listing.estimatedMonthlyRentPkr > 0.0) {
            score += 8
            reasons += "Admin entered est. monthly rent of ${BillFormatters.formatPkr(listing.estimatedMonthlyRentPkr)}/mo"
        }

        return RecommendedListing(
            listing = listing,
            score = score,
            matchReasons = reasons,
            explanation = reasons.joinToString(". ") + "."
        )
    }

    fun isListingAvailable(listing: Listing): Boolean {
        val status = listing.status?.trim().orEmpty()
        return if (status.isNotEmpty()) {
            status.equals(Listing.STATUS_AVAILABLE, ignoreCase = true)
        } else {
            listing.isAvailable
        }
    }

    fun resolvePropertyType(listing: Listing): String {
        return listing.propertyType?.takeIf { it.isNotBlank() } ?: Listing.TYPE_RESIDENTIAL
    }

    fun goalLabel(goal: String?): String = when (goal?.uppercase()) {
        Listing.PURPOSE_LIVE -> "Live"
        Listing.PURPOSE_RENT -> "Rent"
        Listing.PURPOSE_RESALE -> "Resale"
        else -> goal ?: "Live"
    }

    fun propertyTypeLabel(type: String?): String = when (type?.uppercase()) {
        Listing.TYPE_COMMERCIAL -> "Commercial"
        else -> "Residential"
    }
}
