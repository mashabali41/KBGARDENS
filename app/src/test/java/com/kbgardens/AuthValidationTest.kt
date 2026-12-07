package com.kbgardens

import com.kbgardens.data.model.User
import com.kbgardens.ui.auth.AuthViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for First Admin setup validation and role verification helpers.
 */
class AuthValidationTest {

    @Test
    fun validateFirstAdminInput_acceptsValidAdminRegistration() {
        val error = AuthViewModel.validateFirstAdminInput(
            name = "Tariq Mahmood",
            email = "admin@kbgardens.pk",
            password = "StrongPassword123",
            confirmPassword = "StrongPassword123"
        )
        assertNull(error)
    }

    @Test
    fun validateFirstAdminInput_rejectsMismatchedPasswords() {
        val error = AuthViewModel.validateFirstAdminInput(
            name = "Tariq Mahmood",
            email = "admin@kbgardens.pk",
            password = "StrongPassword123",
            confirmPassword = "DifferentPassword"
        )
        assertNotNull(error)
        assertEquals("Passwords do not match.", error)
    }

    @Test
    fun validateFirstAdminInput_rejectsShortPasswordAndInvalidEmail() {
        assertNotNull(
            AuthViewModel.validateFirstAdminInput(
                name = "A",
                email = "admin@kbgardens.pk",
                password = "StrongPassword123",
                confirmPassword = "StrongPassword123"
            )
        )
        assertNotNull(
            AuthViewModel.validateFirstAdminInput(
                name = "Tariq Mahmood",
                email = "not-an-email",
                password = "StrongPassword123",
                confirmPassword = "StrongPassword123"
            )
        )
        assertNotNull(
            AuthViewModel.validateFirstAdminInput(
                name = "Tariq Mahmood",
                email = "admin@kbgardens.pk",
                password = "short",
                confirmPassword = "short"
            )
        )
    }

    @Test
    fun isSupportedRole_onlyAllowsAdminAndResident() {
        assertTrue(AuthViewModel.isSupportedRole(User.ROLE_ADMIN))
        assertTrue(AuthViewModel.isSupportedRole(User.ROLE_RESIDENT))
        assertFalse(AuthViewModel.isSupportedRole("superadmin"))
        assertFalse(AuthViewModel.isSupportedRole(null))
    }
}
