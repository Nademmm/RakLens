package com.example.data

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val VISION_CLIENT_TAG = "ExternalVisionClient"

data class ProviderPingResult(
    val ok: Boolean,
    val latencyMs: Long,
    val httpCode: Int = 0,
    val message: String = ""
)

class ExternalVisionHttpException(
    val provider: ExternalVisionProvider,
    val modelId: String,
    val httpCode: Int,
    val retryAfterSeconds: Long?,
    override val message: String
) : IOException(message) {
    val isAuthError: Boolean get() = httpCode == 401 || httpCode == 403
    val isRateLimit: Boolean get() = httpCode == 429
    val isTransientServer: Boolean get() = httpCode in setOf(408, 429, 500, 502, 503, 504)
}

/**
 * Unified OpenAI-compatible Vision HTTP client (OkHttp) powering Groq, OpenRouter, and Mistral.
 * Supports true coroutine cancellation via OkHttp Call.cancel() for zero-waste hedged racing.
 */
class OpenAiCompatibleVisionClient(
    private val httpClient: OkHttpClient = defaultHttpClient
) {

    suspend fun generateVisionJson(
        provider: ExternalVisionProvider,
        modelId: String,
        apiKey: String,
        promptText: String,
        imageBase64Jpeg: String,
        maxTokens: Int = 8_192,
        timeoutMs: Long = 20_000L
    ): String = withContext(Dispatchers.IO) {
        withTimeout(timeoutMs) {
            try {
                executeVisionRequest(
                    provider = provider,
                    modelId = modelId,
                    apiKey = apiKey,
                    promptText = promptText,
                    imageBase64Jpeg = imageBase64Jpeg,
                    maxTokens = maxTokens,
                    enforceJsonObject = true
                )
            } catch (e: ExternalVisionHttpException) {
                // Some free OpenRouter models reject response_format=json_object with HTTP 400;
                // retry once without response_format and parse JSON from text.
                val msgLower = e.message.lowercase()
                val shouldRetryWithoutJsonMode = e.httpCode == 400 && (
                    "response_format" in msgLower ||
                        "json_object" in msgLower ||
                        "json mode" in msgLower ||
                        "structured" in msgLower
                    )
                if (shouldRetryWithoutJsonMode) {
                    Log.w(VISION_CLIENT_TAG, "${provider.id}/$modelId rejected json_object mode, retrying plain JSON prompt")
                    executeVisionRequest(
                        provider = provider,
                        modelId = modelId,
                        apiKey = apiKey,
                        promptText = promptText,
                        imageBase64Jpeg = imageBase64Jpeg,
                        maxTokens = maxTokens,
                        enforceJsonObject = false
                    )
                } else {
                    throw e
                }
            }
        }
    }

    suspend fun testConnection(
        provider: ExternalVisionProvider,
        apiKey: String
    ): ProviderPingResult = withContext(Dispatchers.IO) {
        val cleanedKey = AiProviderConfig.parseKeyPool(apiKey).firstOrNull().orEmpty()
        if (cleanedKey.isEmpty()) {
            return@withContext ProviderPingResult(ok = false, latencyMs = 0L, message = "API key empty")
        }
        val model = provider.models.first()
        val start = System.currentTimeMillis()
        try {
            val payload = JSONObject().apply {
                put("model", model.modelId)
                put("max_tokens", 8)
                put("temperature", 0.0)
                put(
                    "messages",
                    JSONArray().put(
                        JSONObject().apply {
                            put("role", "user")
                            put("content", "Reply OK")
                        }
                    )
                )
            }
            val raw = withTimeout(10_000L) {
                executeRawPost(provider, model.modelId, cleanedKey, payload.toString())
            }
            val elapsed = System.currentTimeMillis() - start
            val text = extractAssistantContentFromChatCompletion(raw)
            ProviderPingResult(
                ok = text.isNotBlank(),
                latencyMs = elapsed,
                httpCode = 200,
                message = if (text.isNotBlank()) "Connected (${elapsed}ms)" else "Empty reply"
            )
        } catch (e: ExternalVisionHttpException) {
            ProviderPingResult(
                ok = false,
                latencyMs = System.currentTimeMillis() - start,
                httpCode = e.httpCode,
                message = when {
                    e.isAuthError -> "Invalid API key (HTTP ${e.httpCode})"
                    e.isRateLimit -> "Rate limited (HTTP 429)"
                    else -> "HTTP ${e.httpCode}"
                }
            )
        } catch (e: Exception) {
            ProviderPingResult(
                ok = false,
                latencyMs = System.currentTimeMillis() - start,
                message = e.message?.take(60) ?: "Connection failed"
            )
        }
    }

    private suspend fun executeVisionRequest(
        provider: ExternalVisionProvider,
        modelId: String,
        apiKey: String,
        promptText: String,
        imageBase64Jpeg: String,
        maxTokens: Int,
        enforceJsonObject: Boolean
    ): String {
        val contentParts = JSONArray().apply {
            put(
                JSONObject().apply {
                    put("type", "text")
                    put("text", promptText)
                }
            )
            put(
                JSONObject().apply {
                    put("type", "image_url")
                    put(
                        "image_url",
                        JSONObject().apply {
                            put("url", "data:image/jpeg;base64,$imageBase64Jpeg")
                        }
                    )
                }
            )
        }

        val payload = JSONObject().apply {
            put("model", modelId)
            put("temperature", 0.1)
            put("max_tokens", maxTokens)
            if (enforceJsonObject) {
                put("response_format", JSONObject().put("type", "json_object"))
            }
            put(
                "messages",
                JSONArray().apply {
                    put(
                        JSONObject().apply {
                            put("role", "system")
                            put("content", "You are a precise retail shelf auditor. Output ONLY a single valid JSON object matching the requested schema, with no markdown fences or commentary.")
                        }
                    )
                    put(
                        JSONObject().apply {
                            put("role", "user")
                            put("content", contentParts)
                        }
                    )
                }
            )
        }

        val rawBody = executeRawPost(provider, modelId, apiKey, payload.toString())
        val content = extractAssistantContentFromChatCompletion(rawBody)
        if (content.isBlank()) {
            throw IOException("${provider.id}/$modelId returned empty content")
        }
        return stripMarkdownFences(content)
    }

    private suspend fun executeRawPost(
        provider: ExternalVisionProvider,
        modelId: String,
        apiKey: String,
        jsonBody: String
    ): String {
        val requestBuilder = Request.Builder()
            .url(provider.endpointUrl)
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))

        if (provider == ExternalVisionProvider.OPENROUTER) {
            requestBuilder
                .header("HTTP-Referer", "https://github.com/Nademmm/RakLens")
                .header("X-Title", "RakLens")
        }

        val call = httpClient.newCall(requestBuilder.build())
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation {
                call.cancel()
            }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(e)
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { resp ->
                        val bodyText = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                        if (!resp.isSuccessful) {
                            val retryAfter = parseRetryAfterSeconds(resp.header("Retry-After"))
                            val snippet = extractErrorSnippet(bodyText)
                            val err = ExternalVisionHttpException(
                                provider = provider,
                                modelId = modelId,
                                httpCode = resp.code,
                                retryAfterSeconds = retryAfter,
                                message = "${provider.id}/$modelId HTTP ${resp.code}: $snippet"
                            )
                            if (continuation.isActive) {
                                continuation.resumeWithException(err)
                            }
                            return
                        }
                        if (continuation.isActive) {
                            continuation.resume(bodyText)
                        }
                    }
                }
            })
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        private val defaultHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .readTimeout(28, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
        }

        internal fun parseRetryAfterSeconds(headerValue: String?): Long? {
            val trimmed = headerValue?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            return trimmed.toDoubleOrNull()?.toLong()?.takeIf { it > 0L }
        }

        internal fun stripMarkdownFences(raw: String): String {
            val trimmed = raw.trim()
            if (!trimmed.startsWith("```")) return trimmed
            val withoutOpen = trimmed.removePrefix("```json")
                .removePrefix("```JSON")
                .removePrefix("```")
                .trimStart()
            return if (withoutOpen.endsWith("```")) {
                withoutOpen.removeSuffix("```").trim()
            } else {
                withoutOpen.trim()
            }
        }

        internal fun extractAssistantContentFromChatCompletion(rawResponseBody: String): String {
            if (rawResponseBody.isBlank()) return ""
            val root = runCatching { JSONObject(rawResponseBody) }.getOrNull() ?: return ""
            val choices = root.optJSONArray("choices") ?: return ""
            if (choices.length() == 0) return ""
            val message = choices.optJSONObject(0)?.optJSONObject("message") ?: return ""
            val contentAny = message.opt("content") ?: return ""
            return when (contentAny) {
                is String -> contentAny.trim()
                is JSONArray -> buildString {
                    for (i in 0 until contentAny.length()) {
                        val part = contentAny.optJSONObject(i) ?: continue
                        val text = part.optString("text", "")
                        if (text.isNotEmpty()) append(text)
                    }
                }.trim()
                else -> contentAny.toString().trim()
            }
        }

        private fun extractErrorSnippet(bodyText: String): String {
            if (bodyText.isBlank()) return "Empty error body"
            val parsed = runCatching {
                val root = JSONObject(bodyText)
                val errObj = root.optJSONObject("error")
                errObj?.optString("message").takeUnless { it.isNullOrBlank() }
                    ?: root.optString("message").takeUnless { it.isNullOrBlank() }
            }.getOrNull()
            return (parsed ?: bodyText).replace('\n', ' ').take(220)
        }
    }
}
