package com.ameen.aibuilderstudio.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Implement this interface to add another model provider. */
interface AiProvider {
    suspend fun complete(system: String, user: String, onProgress: (Int) -> Unit): String
}

class ClaudeProvider(
    private val apiKey: String,
    private val baseUrl: String,
    private val model: String,
    private val maxTokens: Int,
) : AiProvider {
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .build()

    override suspend fun complete(system: String, user: String, onProgress: (Int) -> Unit): String =
        withContext(Dispatchers.IO) {
            require(apiKey.isNotBlank()) { "Add your Claude API key in Settings first" }
            require(baseUrl.startsWith("https://")) { "AI base URL must start with https://" }
            val body = JSONObject()
                .put("model", model).put("max_tokens", maxTokens).put("stream", true).put("system", system)
                .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", user)))
            val request = Request.Builder()
                .url(baseUrl.trimEnd('/') + "/v1/messages")
                .header("x-api-key", apiKey)
                .header("anthropic-version", "2023-06-01")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(request).execute().use { res ->
                val source = res.body?.source() ?: throw IOException("Empty response")
                if (!res.isSuccessful) throw IOException("AI request failed (${res.code}): ${source.readUtf8().take(800)}")
                val out = StringBuilder()
                var stop: String? = null
                while (true) {
                    ensureActive()
                    val line = source.readUtf8Line() ?: break
                    if (!line.startsWith("data:")) continue
                    val event = JSONObject(line.removePrefix("data:").trim())
                    when (event.optString("type")) {
                        "content_block_delta" -> {
                            val d = event.getJSONObject("delta")
                            if (d.optString("type") == "text_delta") { out.append(d.getString("text")); onProgress(out.length) }
                        }
                        "message_delta" -> stop = event.getJSONObject("delta").optString("stop_reason")
                        "error" -> throw IOException("AI stream error: ${event.getJSONObject("error").optString("message")}")
                    }
                }
                when (stop) {
                    "end_turn", "stop_sequence" -> out.toString()
                    "max_tokens" -> throw IOException("The answer hit the token limit. Raise Max tokens in Settings or ask for a smaller project.")
                    else -> throw IOException("AI response ended unexpectedly (${stop ?: "connection closed"}). Try again.")
                }
            }
        }
}
