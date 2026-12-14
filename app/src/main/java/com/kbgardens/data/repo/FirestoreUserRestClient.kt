package com.kbgardens.data.repo

import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.kbgardens.data.model.User
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Exception raised when the Firestore REST fallback receives an explicit HTTP error
 * response from {@code firestore.googleapis.com} (for example, API disabled,
 * missing database, or permission denied).
 */
class FirestoreRestException(
    val statusCode: Int,
    val statusName: String?,
    message: String
) : IllegalStateException(message)

/**
 * Thrown when Firestore REST confirms {@code users/{uid}} does not exist (HTTP 404 NOT_FOUND
 * for the document path).
 */
class FirestoreUserDocumentMissingException(uid: String) :
    IllegalStateException("User profile document users/$uid not found.")

/**
 * Standard HTTPS REST fallback for reading {@code users/{uid}} when Firestore's gRPC
 * transport fails with {@code UNAVAILABLE} / {@code DEADLINE_EXCEEDED} on mobile networks.
 */
object FirestoreUserRestClient {

    private val ioExecutor = Executors.newCachedThreadPool()

    @JvmStatic
    fun fetchUserProfileAsync(
        projectId: String?,
        apiKey: String?,
        idToken: String?,
        uid: String
    ): Task<User> {
        if (projectId.isNullOrBlank() || idToken.isNullOrBlank() || uid.isBlank()) {
            return Tasks.forException(
                IllegalStateException("Missing Firebase project or authentication token.")
            )
        }
        return Tasks.call(ioExecutor) {
            fetchUserProfileBlocking(
                projectId = projectId.trim(),
                apiKey = apiKey?.trim(),
                idToken = idToken.trim(),
                uid = uid.trim()
            )
        }
    }

    internal fun fetchUserProfileBlocking(
        projectId: String,
        apiKey: String?,
        idToken: String,
        uid: String
    ): User {
        val encodedUid = URLEncoder.encode(uid, "UTF-8")
        val keyParam = apiKey?.takeIf { it.isNotEmpty() }?.let {
            "?key=${URLEncoder.encode(it, "UTF-8")}"
        }.orEmpty()
        val endpoint =
            "https://firestore.googleapis.com/v1/projects/$projectId/databases/(default)/documents/users/$encodedUid$keyParam"

        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Authorization", "Bearer $idToken")
            setRequestProperty("Accept", "application/json")
        }

        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.use { input ->
                BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).readText()
            }.orEmpty()

            if (code in 200..299) {
                return parseUserDocumentJson(body, uid)
                    ?: throw IllegalStateException("Unable to parse user profile from Firestore response.")
            }

            val parsedError = parseRestError(body)
            val errStatus = parsedError.first
            val errMsg = parsedError.second

            if (code == HttpURLConnection.HTTP_NOT_FOUND &&
                errMsg.contains("Document", ignoreCase = true) &&
                errMsg.contains("not found", ignoreCase = true)
            ) {
                throw FirestoreUserDocumentMissingException(uid)
            }

            val displayMsg = if (errMsg.isNotBlank()) {
                errMsg
            } else {
                "Firestore HTTP $code (${errStatus ?: "ERROR"})"
            }
            throw FirestoreRestException(code, errStatus, displayMsg)
        } finally {
            connection.disconnect()
        }
    }

    internal fun parseUserDocumentJson(rawJson: String, fallbackUid: String): User? {
        if (rawJson.isBlank() || !rawJson.contains("\"fields\"")) return null

        val uid = extractTypedStringField(rawJson, "uid")?.takeIf { it.isNotBlank() } ?: fallbackUid
        val name = extractTypedStringField(rawJson, "name")
        val email = extractTypedStringField(rawJson, "email")
        val phone = extractTypedStringField(rawJson, "phone")
        val cnic = extractTypedStringField(rawJson, "cnic")
        val role = extractTypedStringField(rawJson, "role")?.trim()?.lowercase(Locale.US)
        val plotId = extractTypedStringField(rawJson, "plotId")
        val fcmToken = extractTypedStringField(rawJson, "fcmToken")
        val active = extractTypedBooleanField(rawJson, "active") ?: true
        val createdAt = extractTypedIntegerField(rawJson, "createdAt") ?: 0L

        return User(uid, name, email, phone, cnic, role, plotId, fcmToken, active, createdAt)
    }

    internal fun parseRestError(rawJson: String): Pair<String?, String> {
        val status = Regex(""""status"\s*:\s*"([^"]*)"""")
            .find(rawJson)?.groupValues?.getOrNull(1)?.trim()
        val message = Regex(""""message"\s*:\s*"((?:\\.|[^"\\])*)"""")
            .find(rawJson)?.groupValues?.getOrNull(1)
            ?.replace("\\\"", "\"")
            ?.replace("\\n", " ")
            ?.trim()
            .orEmpty()
        return status to message
    }

    private fun extractTypedStringField(json: String, fieldName: String): String? {
        val blockRegex = Regex(
            """"${Regex.escape(fieldName)}"\s*:\s*\{\s*"stringValue"\s*:\s*"((?:\\.|[^"\\])*)"\s*\}""",
            setOf(RegexOption.DOT_MATCHES_ALL)
        )
        return blockRegex.find(json)?.groupValues?.getOrNull(1)
            ?.replace("\\\"", "\"")
            ?.replace("\\n", "\n")
            ?.replace("\\\\", "\\")
    }

    private fun extractTypedBooleanField(json: String, fieldName: String): Boolean? {
        val blockRegex = Regex(
            """"${Regex.escape(fieldName)}"\s*:\s*\{\s*"booleanValue"\s*:\s*(true|false)\s*\}""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        return blockRegex.find(json)?.groupValues?.getOrNull(1)?.lowercase(Locale.US)?.toBooleanStrictOrNull()
    }

    private fun extractTypedIntegerField(json: String, fieldName: String): Long? {
        val blockRegex = Regex(
            """"${Regex.escape(fieldName)}"\s*:\s*\{\s*"integerValue"\s*:\s*"?(-?\d+)"?\s*\}""",
            setOf(RegexOption.DOT_MATCHES_ALL)
        )
        return blockRegex.find(json)?.groupValues?.getOrNull(1)?.toLongOrNull()
    }
}
