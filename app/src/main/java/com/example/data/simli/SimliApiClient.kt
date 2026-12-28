package com.example.data.simli

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class SimliComposeSession(
    val sessionToken: String,
    val iceServersJson: String
)

data class SimliAutoSession(
    val roomUrl: String,
    val sessionId: String
)

/**
 * Lightweight client for Simli's REST API (https://api.simli.ai).
 * Supports:
 * 1) Simli Compose (/compose/token + /compose/ice) for real-time P2P WebRTC video avatar streaming.
 * 2) Simli Auto (/auto/token + /auto/start/{agent_id}) for pre-configured Simli Agents.
 */
class SimliApiClient(
    private val baseUrl: String = "https://api.simli.ai"
) {

    suspend fun createComposeSession(
        apiKey: String,
        faceId: String,
        maxSessionLengthSec: Int = 600,
        maxIdleTimeSec: Int = 180
    ): Result<SimliComposeSession> = withContext(Dispatchers.IO) {
        try {
            val cleanKey = apiKey.trim()
            val cleanFaceId = faceId.trim()
            if (cleanKey.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("يرجى إدخال مفتاح Simli API Key أولاً."))
            }
            if (cleanFaceId.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("يرجى إدخال معرّف الوجه (Face ID) الخاص بسارة."))
            }

            val payload = JSONObject().apply {
                put("faceId", cleanFaceId)
                put("handleSilence", true)
                put("maxSessionLength", maxSessionLengthSec)
                put("maxIdleTime", maxIdleTimeSec)
            }

            val tokenResp = executeRequest(
                method = "POST",
                endpoint = "$baseUrl/compose/token",
                headers = mapOf(
                    "x-simli-api-key" to cleanKey,
                    "Content-Type" to "application/json"
                ),
                body = payload.toString()
            )

            if (tokenResp.code !in 200..299) {
                return@withContext Result.failure(IllegalStateException(formatHttpError(tokenResp.code, tokenResp.body)))
            }

            val tokenJson = JSONObject(tokenResp.body)
            val sessionToken = tokenJson.optString("session_token").trim()
            if (sessionToken.isBlank()) {
                return@withContext Result.failure(IllegalStateException("لم يُرجع خادم Simli رمز جلسة صالح (session_token)."))
            }

            val iceServersJson = fetchIceServersOrFallback(cleanKey)
            Result.success(SimliComposeSession(sessionToken = sessionToken, iceServersJson = iceServersJson))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun createAutoAgentSession(
        apiKey: String,
        agentId: String
    ): Result<SimliAutoSession> = withContext(Dispatchers.IO) {
        try {
            val cleanKey = apiKey.trim()
            val cleanAgentId = agentId.trim()
            if (cleanKey.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("يرجى إدخال مفتاح Simli API Key أولاً."))
            }
            if (cleanAgentId.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("يرجى إدخال معرّف الوكيل (Agent ID) أولاً."))
            }

            val tokenBody = JSONObject().apply {
                put("simliAPIKey", cleanKey)
            }

            val tokenResp = executeRequest(
                method = "POST",
                endpoint = "$baseUrl/auto/token",
                headers = mapOf(
                    "x-simli-api-key" to cleanKey,
                    "Content-Type" to "application/json"
                ),
                body = tokenBody.toString()
            )

            if (tokenResp.code !in 200..299) {
                return@withContext Result.failure(IllegalStateException(formatHttpError(tokenResp.code, tokenResp.body)))
            }

            val sessionToken = JSONObject(tokenResp.body).optString("session_token").trim()
            if (sessionToken.isBlank()) {
                return@withContext Result.failure(IllegalStateException("تعذر استلام رمز جلسة Simli Auto."))
            }

            val encodedAgentId = URLEncoder.encode(cleanAgentId, "UTF-8")
            val startResp = executeRequest(
                method = "GET",
                endpoint = "$baseUrl/auto/start/$encodedAgentId",
                headers = mapOf(
                    "session-token" to sessionToken
                ),
                body = null
            )

            if (startResp.code !in 200..299) {
                return@withContext Result.failure(IllegalStateException(formatHttpError(startResp.code, startResp.body)))
            }

            val startJson = JSONObject(startResp.body)
            val roomUrl = startJson.optString("roomUrl").trim()
            val sessionId = startJson.optString("sessionId").trim()
            if (roomUrl.isBlank()) {
                return@withContext Result.failure(IllegalStateException("لم يُرجع Simli رابط الغرفة (roomUrl)."))
            }

            Result.success(SimliAutoSession(roomUrl = roomUrl, sessionId = sessionId))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun fetchIceServersOrFallback(apiKey: String): String {
        return try {
            val resp = executeRequest(
                method = "GET",
                endpoint = "$baseUrl/compose/ice",
                headers = mapOf("x-simli-api-key" to apiKey),
                body = null
            )
            if (resp.code in 200..299 && resp.body.trim().startsWith("[")) {
                // Validate JSON array before forwarding into WebView
                JSONArray(resp.body).toString()
            } else {
                DEFAULT_ICE_SERVERS_JSON
            }
        } catch (_: Exception) {
            DEFAULT_ICE_SERVERS_JSON
        }
    }

    private fun executeRequest(
        method: String,
        endpoint: String,
        headers: Map<String, String>,
        body: String?
    ): HttpResponse {
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 20_000
            useCaches = false
            headers.forEach { (key, value) -> setRequestProperty(key, value) }
            if (body != null) {
                doOutput = true
            }
        }

        return try {
            if (body != null) {
                OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(body)
                    writer.flush()
                }
            }

            val statusCode = connection.responseCode
            val stream = if (statusCode in 200..299) connection.inputStream else connection.errorStream
            val text = if (stream != null) {
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            } else {
                ""
            }
            HttpResponse(statusCode, text)
        } finally {
            connection.disconnect()
        }
    }

    private fun formatHttpError(code: Int, body: String): String {
        val detail = try {
            val json = JSONObject(body)
            json.optString("detail").ifBlank { json.optString("message").ifBlank { json.optString("reason") } }
        } catch (_: Exception) {
            body.take(140)
        }.trim()

        val prefix = when (code) {
            401 -> "مفتاح Simli API غير صالح (401)."
            403 -> "تم رفض الطلب من Simli (403) — تحقق من الصلاحيات أو رصيد الدقائق أو Face ID."
            404 -> "المعرّف غير موجود في Simli (404) — تحقق من Face ID أو Agent ID."
            422 -> "بيانات الجلسة غير صالحة في Simli (422)."
            429 -> "تم تجاوز حد الجلسات المتزامنة في Simli (429)."
            else -> "فشل الاتصال بـ Simli (رمز $code)."
        }
        return if (detail.isNotBlank()) "$prefix ($detail)" else prefix
    }

    private data class HttpResponse(val code: Int, val body: String)

    companion object {
        const val DEFAULT_ICE_SERVERS_JSON = """[{"urls":["stun:stun.l.google.com:19302"]}]"""
    }
}
