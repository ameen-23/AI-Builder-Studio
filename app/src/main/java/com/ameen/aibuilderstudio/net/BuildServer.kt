package com.ameen.aibuilderstudio.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

data class JobResult(val success: Boolean, val log: String, val artifact: File?, val url: String)

/** Client for the server in build-server/. */
class BuildServer(private val baseUrl: String, private val token: String) {
    private val client = OkHttpClient.Builder()
        .writeTimeout(120, TimeUnit.SECONDS).readTimeout(120, TimeUnit.SECONDS).build()

    private fun request(path: String) = Request.Builder()
        .url(baseUrl.trimEnd('/') + path).header("Authorization", "Bearer $token")

    suspend fun run(
        type: String, zip: File, outDir: File,
        headers: Map<String, String> = emptyMap(), log: (String) -> Unit,
    ): JobResult = withContext(Dispatchers.IO) {
        require(baseUrl.startsWith("https://") && token.isNotBlank()) { "Set your build server URL (https://) and token in Settings first" }
        val create = request("/v1/jobs?type=$type").apply { headers.forEach { (k, v) -> header(k, v) } }
            .post(zip.asRequestBody("application/zip".toMediaType())).build()
        val id = client.newCall(create).execute().use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw IOException("Build server ${r.code}: $text")
            JSONObject(text).getString("id")
        }
        log("Job $id queued")
        var last = ""
        var job: JSONObject
        var failures = 0
        while (true) {
            delay(3000)
            val polled = runCatching {
                client.newCall(request("/v1/jobs/$id").build()).execute().use { r ->
                    if (!r.isSuccessful) throw IOException("Build server ${r.code}")
                    JSONObject(r.body!!.string())
                }
            }.getOrElse { e -> if (++failures > 20) throw e; null } ?: continue
            failures = 0
            job = polled
            val line = "${job.getString("status")} · ${job.optInt("progress")}%"
            if (line != last) { log(line); last = line }
            if (job.getString("status") in listOf("succeeded", "failed")) break
        }
        val ok = job.getString("status") == "succeeded"
        var artifact: File? = null
        val name = job.optString("artifact")
        if (ok && name.isNotEmpty()) {
            log("Downloading $name")
            client.newCall(request("/v1/jobs/$id/artifact").build()).execute().use { r ->
                if (!r.isSuccessful) throw IOException("Artifact download failed: ${r.code}")
                artifact = File(outDir, "${System.currentTimeMillis()}-${File(name).name}").apply {
                    outputStream().use { o -> r.body!!.byteStream().copyTo(o) }
                }
            }
        }
        JobResult(ok, job.optString("log"), artifact, job.optString("url"))
    }
}
