package com.kbgardens

import com.google.android.gms.tasks.RuntimeExecutionException
import com.kbgardens.data.model.User
import com.kbgardens.ui.auth.AuthViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ExecutionException

/**
 * Unit tests for authentication validation and role verification helpers.
 */
class AuthValidationTest {

    @Test
    fun validateLoginInput_acceptsValidCredentials() {
        assertNull(AuthViewModel.validateLoginInput("resident@kbgardens.pk", "StrongPassword123"))
    }

    @Test
    fun validateLoginInput_rejectsInvalidEmailOrShortPassword() {
        assertNotNull(AuthViewModel.validateLoginInput("not-an-email", "StrongPassword123"))
        assertNotNull(AuthViewModel.validateLoginInput("resident@kbgardens.pk", "short"))
    }

    @Test
    fun isSupportedRole_onlyAllowsAdminAndResident() {
        assertTrue(AuthViewModel.isSupportedRole(User.ROLE_ADMIN))
        assertTrue(AuthViewModel.isSupportedRole(User.ROLE_RESIDENT))
        assertFalse(AuthViewModel.isSupportedRole("superadmin"))
        assertFalse(AuthViewModel.isSupportedRole(null))
    }

    @Test
    fun mapErrorMessage_unwrapsExecutionAndRuntimeExceptions() {
        val wrapped = RuntimeExecutionException(
            ExecutionException(IllegalStateException("Profile fetch rejected"))
        )
        val message = AuthViewModel.mapErrorMessage(wrapped)
        assertEquals("Profile fetch rejected", message)
    }
}
