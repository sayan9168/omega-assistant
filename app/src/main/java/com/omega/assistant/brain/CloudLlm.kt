package com.omega.assistant.brain

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * Build the `/v1/chat/completions` endpoint from the configured Base URL.
 * Accepts either the API root (`https://host/v1`) or the full endpoint.
 * Pure function so it can be unit-tested on the JVM.
 */
fun completionEndpoint(baseUrl: String): String {
    val trimmed = baseUrl.trim().trimEnd('/')
    require(trimmed.isNotEmpty()) { "empty Base URL" }
    val endpoint = if (trimmed.endsWith("/chat/completions")) trimmed else "$trimmed/chat/completions"
    val uri = runCatching { java.net.URI(endpoint) }.getOrNull()
    require(
        uri != null && uri.scheme?.equals("https", ignoreCase = true) == true &&
            !uri.host.isNullOrBlank() && uri.userInfo == null && uri.fragment == null
    ) { "Base URL must be a valid HTTPS endpoint without embedded credentials" }
    return endpoint
}

/**
 * OpenAI-compatible `/v1/chat/completions` client built on OkHttp.
 *
 * - 30 second timeouts on connect/read/write/call.
 * - Clear, non-technical messages for no internet, 401, 429 and 5xx.
 * - On invalid JSON it retries ONCE with "Reply with valid JSON only".
 * - The API key is used only in the Authorization header. It is never logged,
 *   never put in an exception message, and never stored in the repository.
 */
class CloudLlm(
    private val baseUrl: String,
    private val model: String,
    private val apiKey: String
) : LlmClient {

    private val http = SHARED_HTTP_CLIENT
    private val json = Json { ignoreUnknownKeys = true }

    /** Sends one tiny, explicit test request to the configured OpenAI-compatible endpoint. */
    suspend fun testConnection() = withContext(Dispatchers.IO) {
        if (model.isBlank()) throw LlmException("Enter a model name before testing the API connection.")
        if (apiKey.isBlank()) throw LlmException("Enter an API key before testing the API connection.")
        val content = send(
            systemPrompt = "You are checking API connectivity. Reply with the single word OK.",
            history = emptyList(),
            userText = "Reply with exactly: OK",
            strictRetry = false
        )
        if (content.isBlank()) throw LlmException("The API connected but returned an empty response.")
    }

    override suspend fun complete(
        systemPrompt: String,
        history: List<ChatTurn>,
        userText: String
    ): OmegaResponse = withContext(Dispatchers.IO) {
        val firstReply = send(systemPrompt, history, userText, strictRetry = false)
        val firstAttempt = runCatching { OmegaResponseParser.parse(firstReply) }
        if (firstAttempt.isSuccess) return@withContext firstAttempt.getOrThrow()

        // One and only one retry with a strict instruction.
        val secondReply = send(systemPrompt, history, userText, strictRetry = true)
        try {
            OmegaResponseParser.parse(secondReply)
        } catch (parseError: OmegaParseException) {
            throw LlmException("Omega could not read the model's reply. Please try again.")
        }
    }

    /** Perform one HTTP call and return the assistant message content. */
    private fun send(
        systemPrompt: String,
        history: List<ChatTurn>,
        userText: String,
        strictRetry: Boolean
    ): String {
        val request = try {
            Request.Builder()
                .url(completionEndpoint(baseUrl))
                .header("Authorization", "Bearer ${apiKey.trim()}")
                .header("Content-Type", "application/json")
                .post(buildRequestBody(systemPrompt, history, userText, strictRetry)
                    .toRequestBody(JSON_MEDIA_TYPE))
                .build()
        } catch (error: IllegalArgumentException) {
            throw LlmException("The Base URL is invalid. Check it in Settings.")
        }

        return try {
            http.newCall(request).execute().use { response ->
                when {
                    response.code == 401 ->
                        throw LlmException("The API key was rejected (401). Check it in Settings.")
                    response.code == 429 ->
                        throw LlmException("Rate limited (429). Wait a moment and try again.")
                    response.code in 500..599 ->
                        throw LlmException("The model service is unavailable (${response.code}). Try again shortly.")
                    !response.isSuccessful ->
                        throw LlmException("The model returned error ${response.code}. Check the Base URL and Model in Settings.")
                }

                val raw = response.body?.string().orEmpty()
                val content = try {
                    json.parseToJsonElement(raw)
                        .jsonObject["choices"]
                        ?.jsonArray
                        ?.firstOrNull()
                        ?.jsonObject
                        ?.get("message")
                        ?.jsonObject
                        ?.get("content")
                        ?.jsonPrimitive
                        ?.content
                } catch (error: Exception) {
                    null
                }
                content ?: throw LlmException("The model returned an empty reply. Please try again.")
            }
        } catch (error: SocketTimeoutException) {
            throw LlmException("The request timed out after 30 seconds. Please try again.")
        } catch (error: UnknownHostException) {
            throw LlmException("No internet connection. Check your connection and try again.")
        } catch (error: IOException) {
            throw LlmException("No internet connection. Check your connection and try again.")
        } catch (error: LlmException) {
            throw error
        } catch (_: Exception) {
            // Keep transport/library details (and any provider URL data) out of user-visible errors.
            throw LlmException("Could not reach the configured API. Check the HTTPS Base URL and server availability.")
        }
    }

    private fun buildRequestBody(
        systemPrompt: String,
        history: List<ChatTurn>,
        userText: String,
        strictRetry: Boolean
    ): String {
        val messages = mutableListOf<JsonElement>()
        messages += message("system", systemPrompt)
        history.forEach { messages += message(it.role, it.content) }
        messages += message("user", userText)
        if (strictRetry) messages += message("user", "Reply with valid JSON only")

        return buildJsonObject {
            put("model", model.trim())
            put("temperature", 0.3)
            put("messages", JsonArray(messages))
        }.toString()
    }

    private fun message(role: String, content: String): JsonObject = buildJsonObject {
        put("role", role)
        put("content", content)
    }

    companion object {
        const val TIMEOUT_SECONDS = 30L
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val SHARED_HTTP_CLIENT = OkHttpClient.Builder()
            .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }
}
