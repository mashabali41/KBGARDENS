package com.kbgardens.ui.complaints

import android.content.Context
import android.net.Uri
import com.google.firebase.auth.FirebaseAuth
import com.kbgardens.BuildConfig
import com.kbgardens.data.repo.ImageCompressionHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

/**
 * Client for the KB Gardens FastAPI YOLO11 complaint vision backend.
 */
open class ComplaintVisionClient {

    open fun getServerUrl(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_VISION_SERVER_URL, null)
        return if (saved != null) {
            normalizeBaseUrl(saved)
        } else {
            normalizeBaseUrl(BuildConfig.YOLO_SERVER_URL)
        }
    }

    open fun saveServerUrl(context: Context, rawUrl: String): String {
        val normalized = normalizeBaseUrl(rawUrl)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_VISION_SERVER_URL, normalized)
            .apply()
        return normalized
    }

    open suspend fun analyzePhoto(
        context: Context,
        photoUri: Uri,
        serverBaseUrl: String
    ): ComplaintVisionAnalysis {
        val baseUrl = normalizeBaseUrl(serverBaseUrl)
        if (baseUrl.isEmpty()) {
            throw IllegalStateException("YOLO Vision Server URL is not configured.")
        }

        val idToken = try {
            FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

        return withContext(Dispatchers.IO) {
            val imageDataUri = ImageCompressionHelper.compressToFirestoreDataUri(
                context.applicationContext.contentResolver,
                photoUri
            )
            val payload = JSONObject().apply {
                put("imageBase64", imageDataUri)
            }
            val responseJson = executePostJson(
                targetUrl = "$baseUrl$ANALYZE_PATH",
                idToken = idToken,
                bodyJson = payload.toString()
            )
            parseVisionAnalysis(responseJson)
        }
    }

    companion object {
        private const val PREFS_NAME = "kb_gardens_prefs"
        private const val KEY_VISION_SERVER_URL = "yolo_vision_server_url"
        private const val ANALYZE_PATH = "/api/v1/complaints/analyze-photo"

        internal fun normalizeBaseUrl(rawUrl: String?): String {
            if (rawUrl == null) return ""
            var normalized = rawUrl.trim().trimEnd('/')
            val suffixes = arrayOf(
                "/health",
                "/api/v1/complaints/analyze-photo",
                "/api/v1/complaints/vision-classes"
            )
            for (suffix in suffixes) {
                if (normalized.endsWith(suffix)) {
                    normalized = normalized.substring(0, normalized.length - suffix.length)
                        .trimEnd('/')
                    break
                }
            }
            return normalized
        }

        internal fun isValidServerUrl(rawUrl: String?): Boolean {
            val trimmed = normalizeBaseUrl(rawUrl)
            if (trimmed.isEmpty()) return true
            val parsed = try {
                URL(trimmed)
            } catch (_: Exception) {
                return false
            }
            val protocol = parsed.protocol?.lowercase() ?: return false
            val host = parsed.host?.lowercase()?.trim() ?: return false
            if (host.isEmpty()) return false
            if (protocol == "https") return true
            if (protocol != "http") return false
            return isLocalOrLanHost(host)
        }

        private fun isLocalOrLanHost(host: String): Boolean {
            if (host == "localhost" || host == "127.0.0.1" || host == "10.0.2.2" || host.endsWith(".local")) {
                return true
            }
            val parts = host.split(".")
            if (parts.size != 4) return false
            val octets = parts.map { it.toIntOrNull() ?: return false }
            if (octets.any { it !in 0..255 }) return false
            val first = octets[0]
            val second = octets[1]
            return first == 10 ||
                (first == 192 && second == 168) ||
                (first == 172 && second in 16..31)
        }

        internal fun parseVisionAnalysis(jsonText: String): ComplaintVisionAnalysis {
            val root = SimpleJsonParser(jsonText).parseObject()
            val detArray = root["detections"] as? List<*> ?: emptyList<Any?>()
            val detections = buildList {
                for (item in detArray) {
                    val obj = item as? Map<*, *> ?: continue
                    val normArray = obj["normalizedBbox"] as? List<*>
                    val bbox = buildList {
                        if (normArray != null && normArray.size >= 4) {
                            for (j in 0 until 4) {
                                add(asDouble(normArray[j], 0.0).toFloat().coerceIn(0f, 1f))
                            }
                        }
                    }
                    val className = asString(obj["className"])
                    add(
                        ComplaintVisionDetection(
                            classId = asInt(obj["classId"], -1),
                            className = className,
                            displayLabel = asString(obj["displayLabel"]).ifBlank {
                                className.ifBlank { "Issue" }
                            },
                            confidence = asDouble(obj["confidence"], 0.0),
                            category = asString(obj["category"]).ifBlank { "OTHER" }.uppercase(),
                            urgency = asString(obj["urgency"]).ifBlank { "MEDIUM" }.uppercase(),
                            guidanceTip = asString(obj["guidanceTip"]),
                            normalizedBbox = bbox
                        )
                    )
                }
            }

            return ComplaintVisionAnalysis(
                modelName = asString(root["modelName"]).ifBlank { "yolo11n.pt" },
                imageWidth = asInt(root["imageWidth"], 0),
                imageHeight = asInt(root["imageHeight"], 0),
                inferenceMs = asDouble(root["inferenceMs"], 0.0),
                detections = detections,
                suggestedCategory = asNullableString(root["suggestedCategory"])?.uppercase(),
                suggestedUrgency = asNullableString(root["suggestedUrgency"])?.uppercase(),
                summary = asString(root["summary"]),
                guidanceTip = asString(root["guidanceTip"]),
                cacheHit = (root["cacheHit"] as? Boolean) ?: false
            )
        }

        private fun asString(value: Any?): String = (value as? String)?.trim() ?: ""

        private fun asNullableString(value: Any?): String? =
            (value as? String)?.trim()?.takeIf { it.isNotEmpty() }

        private fun asInt(value: Any?, default: Int): Int = when (value) {
            is Number -> value.toInt()
            is String -> value.toIntOrNull() ?: default
            else -> default
        }

        private fun asDouble(value: Any?, default: Double): Double = when (value) {
            is Number -> value.toDouble()
            is String -> value.toDoubleOrNull() ?: default
            else -> default
        }

        private class SimpleJsonParser(private val text: String) {
            private var pos = 0

            fun parseObject(): Map<String, Any?> {
                skipWhitespace()
                val value = parseValue()
                @Suppress("UNCHECKED_CAST")
                return value as? Map<String, Any?>
                    ?: throw IllegalArgumentException("Expected JSON object")
            }

            private fun parseValue(): Any? {
                skipWhitespace()
                if (pos >= text.length) throw IllegalArgumentException("Unexpected end of JSON")
                return when (text[pos]) {
                    '{' -> parseObj()
                    '[' -> parseArr()
                    '"' -> parseStr()
                    't', 'f' -> parseBool()
                    'n' -> parseNull()
                    else -> parseNum()
                }
            }

            private fun parseObj(): Map<String, Any?> {
                pos++ // '{'
                val map = linkedMapOf<String, Any?>()
                skipWhitespace()
                if (pos < text.length && text[pos] == '}') {
                    pos++
                    return map
                }
                while (pos < text.length) {
                    skipWhitespace()
                    val key = parseStr()
                    skipWhitespace()
                    if (pos >= text.length || text[pos] != ':') {
                        throw IllegalArgumentException("Expected ':' in JSON object")
                    }
                    pos++
                    map[key] = parseValue()
                    skipWhitespace()
                    if (pos < text.length && text[pos] == ',') {
                        pos++
                    } else if (pos < text.length && text[pos] == '}') {
                        pos++
                        return map
                    } else {
                        throw IllegalArgumentException("Expected ',' or '}' in JSON object")
                    }
                }
                return map
            }

            private fun parseArr(): List<Any?> {
                pos++ // '['
                val list = mutableListOf<Any?>()
                skipWhitespace()
                if (pos < text.length && text[pos] == ']') {
                    pos++
                    return list
                }
                while (pos < text.length) {
                    list.add(parseValue())
                    skipWhitespace()
                    if (pos < text.length && text[pos] == ',') {
                        pos++
                    } else if (pos < text.length && text[pos] == ']') {
                        pos++
                        return list
                    } else {
                        throw IllegalArgumentException("Expected ',' or ']' in JSON array")
                    }
                }
                return list
            }

            private fun parseStr(): String {
                if (pos >= text.length || text[pos] != '"') {
                    throw IllegalArgumentException("Expected '\"' in JSON string")
                }
                pos++
                val sb = StringBuilder()
                while (pos < text.length) {
                    val ch = text[pos++]
                    if (ch == '"') return sb.toString()
                    if (ch == '\\' && pos < text.length) {
                        val esc = text[pos++]
                        when (esc) {
                            '"', '\\', '/' -> sb.append(esc)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> if (pos + 4 <= text.length) {
                                sb.append(text.substring(pos, pos + 4).toInt(16).toChar())
                                pos += 4
                            }
                            else -> sb.append(esc)
                        }
                    } else {
                        sb.append(ch)
                    }
                }
                throw IllegalArgumentException("Unterminated JSON string")
            }

            private fun parseBool(): Boolean {
                return if (text.startsWith("true", pos)) {
                    pos += 4
                    true
                } else if (text.startsWith("false", pos)) {
                    pos += 5
                    false
                } else {
                    throw IllegalArgumentException("Invalid boolean in JSON")
                }
            }

            private fun parseNull(): Any? {
                if (text.startsWith("null", pos)) {
                    pos += 4
                    return null
                }
                throw IllegalArgumentException("Invalid null in JSON")
            }

            private fun parseNum(): Number {
                val start = pos
                while (pos < text.length && text[pos] in "-0123456789.eE+") {
                    pos++
                }
                val token = text.substring(start, pos)
                return if (token.contains('.') || token.contains('e') || token.contains('E')) {
                    token.toDouble()
                } else {
                    token.toLong()
                }
            }

            private fun skipWhitespace() {
                while (pos < text.length && text[pos].isWhitespace()) {
                    pos++
                }
            }
        }

        private fun executePostJson(
            targetUrl: String,
            idToken: String?,
            bodyJson: String
        ): String {
            val url = URL(targetUrl)
            val isLocalHost = url.host?.lowercase()?.let(::isLocalOrLanHost) == true
            val conn = (url.openConnection() as HttpURLConnection)
            try {
                conn.requestMethod = "POST"
                conn.connectTimeout = if (isLocalHost) 4_000 else 12_000
                conn.readTimeout = if (isLocalHost) 20_000 else 30_000
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                conn.setRequestProperty("Accept", "application/json")
                if (!idToken.isNullOrBlank()) {
                    conn.setRequestProperty("Authorization", "Bearer $idToken")
                }

                val outBytes = bodyJson.toByteArray(StandardCharsets.UTF_8)
                conn.setFixedLengthStreamingMode(outBytes.size)
                conn.outputStream.use { os: OutputStream ->
                    os.write(outBytes)
                }

                val status = conn.responseCode
                val stream = if (status in 200..299) conn.inputStream else conn.errorStream
                val responseText = readStream(stream)
                if (status !in 200..299) {
                    val detail = try {
                        JSONObject(responseText).optString("detail", "").trim()
                    } catch (_: Exception) {
                        ""
                    }
                    if (status == 503) {
                        throw IllegalStateException(
                            detail.ifEmpty {
                                "YOLO model weights are not loaded on the server yet. You can still submit your complaint normally."
                            }
                        )
                    }
                    throw IllegalStateException(
                        detail.ifEmpty { "YOLO vision API returned HTTP $status." }
                    )
                }
                return responseText
            } finally {
                conn.disconnect()
            }
        }

        private fun readStream(stream: InputStream?): String {
            if (stream == null) return ""
            val sb = StringBuilder()
            BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    sb.append(line)
                }
            }
            return sb.toString()
        }
    }
}
