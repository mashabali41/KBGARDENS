package com.kbgardens

import com.kbgardens.data.model.Plot
import com.kbgardens.data.model.User
import com.kbgardens.ui.admin.AdminResidentsViewModel
import com.kbgardens.ui.admin.ResidentFormState
import com.kbgardens.ui.admin.ResidentListItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for resident form validation, plot availability rules, and search filtering.
 */
class AdminResidentsValidationTest {

    private val vacantPlot = Plot("st1_p1", "1", "St#1", "25x50 ft", 5.0, Plot.STATUS_VACANT, null, null)
    private val occupiedPlot = Plot("st3_p2", "2", "St#3", "25x50 ft", 5.0, Plot.STATUS_OCCUPIED, "uid_other", "Ali")
    private val plots = listOf(vacantPlot, occupiedPlot)

    @Test
    fun validateResidentForm_acceptsValidNewResident() {
        val form = ResidentFormState(
            isEditing = false,
            name = "Usman Khan",
            email = "usman@kbgardens.pk",
            phone = "0300-1234567",
            selectedStreet = "St#1",
            selectedPlotId = "st1_p1",
            temporaryPassword = "TempPassword1"
        )
        val validated = AdminResidentsViewModel.validateResidentForm(form, plots)
        assertFalse(AdminResidentsViewModel.hasErrors(validated))
    }

    @Test
    fun validateResidentForm_rejectsInvalidFieldsAndOccupiedPlot() {
        val form = ResidentFormState(
            isEditing = false,
            name = "A",
            email = "bad-email",
            phone = "123",
            selectedStreet = "St#3",
            selectedPlotId = "st3_p2",
            temporaryPassword = "123"
        )
        val validated = AdminResidentsViewModel.validateResidentForm(form, plots)
        assertTrue(AdminResidentsViewModel.hasErrors(validated))
        assertNotNull(validated.nameError)
        assertNotNull(validated.emailError)
        assertNotNull(validated.phoneError)
        assertNotNull(validated.plotError)
        assertNotNull(validated.passwordError)
    }

    @Test
    fun validateResidentForm_allowsKeepingOwnPlotDuringEdit() {
        val form = ResidentFormState(
            isEditing = true,
            editingUid = "uid_other",
            previousPlotId = "st3_p2",
            name = "Ali Raza",
            email = "ali@kbgardens.pk",
            phone = "+923001234567",
            selectedStreet = "St#3",
            selectedPlotId = "st3_p2"
        )
        val validated = AdminResidentsViewModel.validateResidentForm(form, plots)
        assertFalse(AdminResidentsViewModel.hasErrors(validated))
    }

    @Test
    fun filterResidents_matchesByNameStreetOrPlotNumber() {
        val resident1 = ResidentListItem(
            user = User("u1", "Bilal Ahmed", "bilal@kb.pk", "03001112223", null, User.ROLE_RESIDENT, "st1_p1", null, true, 1L),
            plot = vacantPlot
        )
        val resident2 = ResidentListItem(
            user = User("u2", "Sana Tariq", "sana@kb.pk", "03004445556", null, User.ROLE_RESIDENT, "st3_p2", null, false, 2L),
            plot = occupiedPlot
        )
        val items = listOf(resident1, resident2)

        assertEquals(listOf(resident1), AdminResidentsViewModel.filterResidents(items, "bilal"))
        assertEquals(listOf(resident2), AdminResidentsViewModel.filterResidents(items, "St#3"))
        assertEquals(listOf(resident2), AdminResidentsViewModel.filterResidents(items, "2"))
        assertEquals(2, AdminResidentsViewModel.filterResidents(items, "").size)
    }
}
