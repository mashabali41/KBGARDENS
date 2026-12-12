package com.kbgardens

import com.kbgardens.data.model.Complaint
import com.kbgardens.ui.complaints.AdminComplaintsUiState
import com.kbgardens.ui.complaints.AdminComplaintsViewModel
import com.kbgardens.ui.complaints.ResidentComplaintsUiState
import com.kbgardens.ui.complaints.ResidentComplaintsViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Unit tests for complaint validation, filtering, admin update rules, and status history entries.
 */
class ComplaintsLogicTest {

    private val c1 = Complaint(
        "c1", "st1_p1", "St#1", "1", "u1", "Ali",
        Complaint.CATEGORY_WATER, "Water", "Low water pressure since morning",
        null, Complaint.STATUS_OPEN, "",
        listOf(Complaint.StatusHistoryEntry(Complaint.STATUS_OPEN, "Submitted", "u1", "Ali", 100L)),
        100L, 100L
    )

    private val c2 = Complaint(
        "c2", "st4_p2", "St#4", "2", "u2", "Sana",
        Complaint.CATEGORY_SECURITY, "Security", "Street light near gate is flickering",
        null, Complaint.STATUS_IN_PROGRESS, "Electrician dispatched",
        listOf(
            Complaint.StatusHistoryEntry(Complaint.STATUS_OPEN, "Submitted", "u2", "Sana", 200L),
            Complaint.StatusHistoryEntry(Complaint.STATUS_IN_PROGRESS, "Electrician dispatched", "a1", "Admin", 300L)
        ),
        200L, 300L
    )

    @Test
    fun validateDescription_requiresAtLeastTenChars() {
        assertNotNull(ResidentComplaintsViewModel.validateDescription("too short"))
        assertNull(ResidentComplaintsViewModel.validateDescription("Water supply has been off since 8 AM"))
    }

    @Test
    fun residentAndAdminFilters_filterCorrectly() {
        val list = listOf(c1, c2)
        assertEquals(2, ResidentComplaintsViewModel.filterComplaintsByStatus(list, ResidentComplaintsUiState.FILTER_ALL).size)
        assertEquals(listOf(c1), ResidentComplaintsViewModel.filterComplaintsByStatus(list, Complaint.STATUS_OPEN))

        assertEquals(
            listOf(c2),
            AdminComplaintsViewModel.filterComplaints(
                list,
                statusFilter = Complaint.STATUS_IN_PROGRESS,
                categoryFilter = Complaint.CATEGORY_SECURITY,
                streetFilter = "St#4"
            )
        )
        assertEquals(
            list,
            AdminComplaintsViewModel.filterComplaints(
                list,
                AdminComplaintsUiState.FILTER_ALL,
                AdminComplaintsUiState.FILTER_ALL,
                AdminComplaintsUiState.FILTER_ALL
            )
        )
    }

    @Test
    fun validateAdminUpdate_enforcesMeaningfulChangeAndResolutionNote() {
        assertNotNull(
            AdminComplaintsViewModel.validateAdminUpdate(
                originalStatus = Complaint.STATUS_OPEN,
                originalReply = "",
                newStatus = Complaint.STATUS_OPEN,
                newReply = ""
            )
        )
        assertNotNull(
            AdminComplaintsViewModel.validateAdminUpdate(
                originalStatus = Complaint.STATUS_IN_PROGRESS,
                originalReply = "Checking",
                newStatus = Complaint.STATUS_RESOLVED,
                newReply = ""
            )
        )
        assertNull(
            AdminComplaintsViewModel.validateAdminUpdate(
                originalStatus = Complaint.STATUS_OPEN,
                originalReply = "",
                newStatus = Complaint.STATUS_RESOLVED,
                newReply = "Valve replaced and supply restored."
            )
        )
    }
}
