package com.kbgardens

import com.kbgardens.data.model.Announcement
import com.kbgardens.ui.announcements.AnnouncementsViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Unit tests for announcement validation and urgent/pinned priority ordering.
 */
class AnnouncementsLogicTest {

    @Test
    fun validateAnnouncement_requiresValidTitleAndBody() {
        val (titleErr, bodyErr) = AnnouncementsViewModel.validateAnnouncement("Hi", "Ok")
        assertNotNull(titleErr)
        assertNotNull(bodyErr)

        val (validTitleErr, validBodyErr) = AnnouncementsViewModel.validateAnnouncement(
            "Water Maintenance",
            "Water supply will be paused from 2 PM to 4 PM for tank cleaning."
        )
        assertNull(validTitleErr)
        assertNull(validBodyErr)
    }

    @Test
    fun sortForDisplay_prioritizesUrgentAndPinnedThenNewestFirst() {
        val normalNew = Announcement(
            "a1", "New Notice", "Details", Announcement.CATEGORY_NOTICE,
            Announcement.PRIORITY_NORMAL, false, "admin1", "Admin", 300L
        )
        val urgentOld = Announcement(
            "a2", "Urgent Gate Alert", "Details", Announcement.CATEGORY_SECURITY,
            Announcement.PRIORITY_URGENT, true, "admin1", "Admin", 100L
        )
        val importantMid = Announcement(
            "a3", "Important Notice", "Details", Announcement.CATEGORY_NOTICE,
            Announcement.PRIORITY_IMPORTANT, false, "admin1", "Admin", 200L
        )

        val sorted = AnnouncementsViewModel.sortForDisplay(listOf(normalNew, urgentOld, importantMid))
        assertEquals(listOf(urgentOld, normalNew, importantMid), sorted)
    }
}
