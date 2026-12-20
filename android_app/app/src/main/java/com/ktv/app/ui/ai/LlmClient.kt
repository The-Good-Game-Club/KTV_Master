package com.ktv.app.ui.ai

import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

enum class LlmErrorKind {
    AUTH,
    RATE_LIMIT,
    HTTP_OTHER,
    NETWORK,
    MALFORMED_RESPONSE,
}

sealed class LlmCallResult {
    data class Success(val content: String, val latencyMs: Long) : LlmCallResult()
    data class Failure(
        val kind: LlmErrorKind,
        val httpCode: Int = 0,
        val detail: String = "",
    ) : LlmCallResult()
}

/**
 * OpenAI-compatible non-streaming chat-completions client using HttpURLConnection + org.json.
 * Never logs API keys, Authorization headers, or user lyrics.
 */
object LlmClient {
    private const val TAG = "KTV_AI"
    private const val TIMEOUT_MS = 60_000

    fun chatCompletion(
        config: ResolvedLlmConfig,
        systemPrompt: String,
        userContent: String,
    ): LlmCallResult {
        val base = config.baseUrl.trim().trimEnd('/')
        if (!AiPrefs.isValidHttpsUrl(base)) {
            return LlmCallResult.Failure(LlmErrorKind.NETWORK, detail = "Invalid HTTPS base URL")
        }
        val endpoint = "$base/chat/completions"

        val payload = JSONObject().apply {
            put("model", config.model)
            put("temperature", 0.1)
            put(
                "messages",
                JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "system")
                        put("content", systemPrompt)
                    })
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", userContent)
                    })
                },
            )
        }.toString()

        val t0 = System.currentTimeMillis()
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Authorization", "Bearer ${config.apiKey}")
                setRequestProperty("x-opencode-session", "ktv-" + java.util.UUID.randomUUID())
                setRequestProperty("User-Agent", "KtvApp/1.1")
            }
            conn.outputStream.use { os ->
                os.write(payload.toByteArray(Charsets.UTF_8))
                os.flush()
            }

            val code = conn.responseCode
            val latency = System.currentTimeMillis() - t0
            Log.i(TAG, "chatCompletion mode=${config.mode.key} http=$code ms=$latency")

            if (code == HttpURLConnection.HTTP_OK) {
                val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val root = JSONObject(raw)
                val choices = root.optJSONArray("choices")
                if (choices == null || choices.length() == 0) {
                    return LlmCallResult.Failure(LlmErrorKind.MALFORMED_RESPONSE, code, "Missing choices[]")
                }
                val msg = choices.optJSONObject(0)?.optJSONObject("message")
                val content = msg?.optString("content", "")?.trim().orEmpty()
                if (content.isEmpty()) {
                    return LlmCallResult.Failure(LlmErrorKind.MALFORMED_RESPONSE, code, "Empty message content")
                }
                LlmCallResult.Success(content, latency)
            } else {
                val errBody = runCatching {
                    conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                }.getOrNull().orEmpty().take(200)
                val kind = when (code) {
                    401, 403 -> LlmErrorKind.AUTH
                    429 -> LlmErrorKind.RATE_LIMIT
                    else -> LlmErrorKind.HTTP_OTHER
                }
                LlmCallResult.Failure(kind, code, errBody)
            }
        } catch (e: SocketTimeoutException) {
            Log.w(TAG, "chatCompletion timeout")
            LlmCallResult.Failure(LlmErrorKind.NETWORK, detail = "Timeout")
        } catch (e: IOException) {
            Log.w(TAG, "chatCompletion io error: ${e.javaClass.simpleName}")
            LlmCallResult.Failure(LlmErrorKind.NETWORK, detail = e.javaClass.simpleName)
        } catch (e: Throwable) {
            Log.w(TAG, "chatCompletion parse/other error: ${e.javaClass.simpleName}")
            LlmCallResult.Failure(LlmErrorKind.MALFORMED_RESPONSE, detail = e.javaClass.simpleName)
        } finally {
            try { conn?.disconnect() } catch (_: Throwable) {}
        }
    }

    fun testConnection(config: ResolvedLlmConfig): LlmCallResult {
        return chatCompletion(
            config = config,
            systemPrompt = "You are a connectivity check endpoint. Reply ONLY with {\"ok\":true}.",
            userContent = "ping",
        )
    }
}
