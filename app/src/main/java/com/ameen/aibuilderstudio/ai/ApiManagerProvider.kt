package com.ameen.aibuilderstudio.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class ApiProviderConfig(
    val id: String,
    val name: String,
    val endpoint: String,
    val model: String,
    val apiKey: String,
)

class ApiManagerProvider(private val providers: List<ApiProviderConfig>) : AiProvider {
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(240, TimeUnit.SECONDS)
        .callTimeout(270, TimeUnit.SECONDS)
        .build()

    override suspend fun complete(system: String, user: String, onProgress: (Int) -> Unit): String =
        withContext(Dispatchers.IO) {
            val ready = providers.filter { it.apiKey.isNotBlank() && it.endpoint.startsWith("https://") && it.model.isNotBlank() }
            require(ready.isNotEmpty()) { "Add and save at least one working provider in API Manager." }
            val failures = mutableListOf<String>()
            for (provider in ready) {
                ensureActive()
                try {
                    onProgress(0)
                    val answer = if (provider.id == "gemini" ||
                        provider.endpoint.contains("generativelanguage.googleapis.com")) {
                        gemini(provider, system, user)
                    } else {
                        openAiCompatible(provider, system, user)
                    }
                    if (answer.isNotBlank()) {
                        onProgress(answer.length)
                        return@withContext answer
                    }
                    throw IOException("Provider returned an empty answer")
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    failures += "${provider.name}: ${e.message ?: "request failed"}"
                }
            }
            throw IOException("All saved AI providers failed:\n" + failures.joinToString("\n"))
        }

    private fun openAiCompatible(p: ApiProviderConfig, system: String, user: String): String {
        val base = p.endpoint.trimEnd('/')
        val url = if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
        val body = JSONObject()
            .put("model", p.model)
            .put("stream", false)
            .put("max_tokens", 32000)
            .put("messages", org.json.JSONArray()
                .put(JSONObject().put("role", "system").put("content", system))
                .put(JSONObject().put("role", "user").put("content", user)))
        val request = Request.Builder().url(url)
            .header("Authorization", "Bearer ${p.apiKey}")
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        return client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}: ${raw.take(700)}")
            val json = JSONObject(raw)
            val message = json.getJSONArray("choices").getJSONObject(0).getJSONObject("message")
            val value = message.opt("content")
            if (value is String) value else if (value is org.json.JSONArray) {
                (0 until value.length()).mapNotNull { i -> value.optJSONObject(i)?.optString("text") }.joinToString("")
            } else ""
        }
    }

    private fun gemini(p: ApiProviderConfig, system: String, user: String): String {
        val base = p.endpoint.trimEnd('/')
        val url = if (base.contains(":generateContent")) base
            else "$base/models/${p.model}:generateContent?key=${java.net.URLEncoder.encode(p.apiKey, "UTF-8")}"
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", org.json.JSONArray().put(JSONObject().put("text", system))))
            .put("contents", org.json.JSONArray().put(JSONObject().put("role", "user")
                .put("parts", org.json.JSONArray().put(JSONObject().put("text", user)))))
            .put("generationConfig", JSONObject().put("maxOutputTokens", 32000))
        val request = Request.Builder().url(url)
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        return client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}: ${raw.take(700)}")
            JSONObject(raw).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts").getJSONObject(0).optString("text")
        }
    }
}
