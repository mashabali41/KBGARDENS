package com.kbgardens

import com.google.android.gms.tasks.RuntimeExecutionException
import com.kbgardens.data.model.User
import com.kbgardens.data.repo.FirestoreRestException
import com.kbgardens.data.repo.FirestoreUserRestClient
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

        val restPermDenied = FirestoreRestException(403, "PERMISSION_DENIED", "Missing or insufficient permissions.")
        assertTrue(AuthViewModel.mapErrorMessage(restPermDenied).contains("Firestore permission denied"))
    }

    @Test
    fun firestoreUserRestClient_parsesDocumentAndErrors() {
        val docJson = """
            {
              "name": "projects/kb-gardens-488a6/databases/(default)/documents/users/uid123",
              "fields": {
                "uid": { "stringValue": "uid123" },
                "name": { "stringValue": "Raja Umair" },
                "email": { "stringValue": "rajaumairrrrr@gmail.com" },
                "role": { "stringValue": "resident" },
                "plotId": { "stringValue": "st1_p2" },
                "active": { "booleanValue": true },
                "createdAt": { "integerValue": "1734000000000" }
              }
            }
        """.trimIndent()
        val parsed = FirestoreUserRestClient.parseUserDocumentJson(docJson, "fallback")
        assertNotNull(parsed)
        assertEquals("uid123", parsed?.uid)
        assertEquals("Raja Umair", parsed?.name)
        assertEquals(User.ROLE_RESIDENT, parsed?.role)
        assertEquals("st1_p2", parsed?.plotId)
        assertTrue(parsed?.isActive == true)
        assertEquals(1734000000000L, parsed?.createdAt)

        val errJson = """{"error":{"code":404,"message":"Document \"projects/x/databases/(default)/documents/users/u\" not found.","status":"NOT_FOUND"}}"""
        val (status, msg) = FirestoreUserRestClient.parseRestError(errJson)
        assertEquals("NOT_FOUND", status)
        assertTrue(msg.contains("not found"))
    }
}
