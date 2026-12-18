package com.ameen.aibuilderstudio.net

import com.ameen.aibuilderstudio.core.WorkerBundle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException

data class Account(val id: String, val name: String)
data class Deployed(val url: String, val verified: Boolean)

/** Cloudflare v4 REST client: Workers, D1, R2 and Workers custom domains. */
class Cloudflare(private val token: String) {
    private val client = OkHttpClient()
    private val api = "https://api.cloudflare.com/client/v4"
    private val json = "application/json".toMediaType()

    private suspend fun call(method: String, path: String, body: RequestBody? = null): JSONObject = withContext(Dispatchers.IO) {
        require(token.isNotBlank()) { "Add your Cloudflare API token in Settings first" }
        val req = Request.Builder().url(api + path).header("Authorization", "Bearer $token").method(method, body).build()
        client.newCall(req).execute().use { res ->
            val text = res.body?.string().orEmpty()
            val obj = runCatching { JSONObject(text) }.getOrNull()
                ?: throw IOException("Cloudflare returned ${res.code}: ${text.take(400)}")
            if (!res.isSuccessful || !obj.optBoolean("success", false))
                throw IOException("Cloudflare ${res.code}: ${obj.optJSONArray("errors") ?: text.take(400)}")
            obj
        }
    }

    private fun JSONObject.body() = toString().toRequestBody(json)

    suspend fun accounts(): List<Account> {
        val arr = call("GET", "/accounts").getJSONArray("result")
        return List(arr.length()) { arr.getJSONObject(it).let { o -> Account(o.getString("id"), o.getString("name")) } }
    }

    suspend fun listD1(account: String): List<String> {
        val arr = call("GET", "/accounts/$account/d1/database?per_page=100").getJSONArray("result")
        return List(arr.length()) { arr.getJSONObject(it).getString("name") }
    }

    private suspend fun ensureD1(account: String, name: String, log: (String) -> Unit): String {
        val url = "$api/accounts/$account/d1/database".toHttpUrl().newBuilder().addQueryParameter("name", name).build()
        val arr = call("GET", url.toString().removePrefix(api)).getJSONArray("result")
        for (i in 0 until arr.length()) arr.getJSONObject(i).let {
            if (it.getString("name") == name) { log("Using existing D1 database $name"); return it.getString("uuid") }
        }
        log("Creating D1 database $name")
        return call("POST", "/accounts/$account/d1/database", JSONObject().put("name", name).body())
            .getJSONObject("result").getString("uuid")
    }

    suspend fun listR2(account: String): List<String> {
        val arr = call("GET", "/accounts/$account/r2/buckets").getJSONObject("result").getJSONArray("buckets")
        return List(arr.length()) { arr.getJSONObject(it).getString("name") }
    }

    suspend fun createR2(account: String, name: String) {
        call("POST", "/accounts/$account/r2/buckets", JSONObject().put("name", name).body())
    }

    suspend fun deployWorker(
        account: String, name: String, projectDir: File,
        adminPassword: String, r2Bucket: String, log: (String) -> Unit,
    ): Deployed {
        val modules = withContext(Dispatchers.IO) { WorkerBundle.build(projectDir) }
        val bindings = JSONArray()
        val schema = File(projectDir, "schema.sql")
        if (schema.isFile) {
            val id = ensureD1(account, "$name-db", log)
            log("Applying schema.sql")
            call("POST", "/accounts/$account/d1/database/$id/query", JSONObject().put("sql", schema.readText()).body())
            bindings.put(JSONObject().put("type", "d1").put("name", "DB").put("id", id))
        }
        if (adminPassword.isNotBlank())
            bindings.put(JSONObject().put("type", "secret_text").put("name", "ADMIN_PASSWORD").put("text", adminPassword))
        if (r2Bucket.isNotBlank())
            bindings.put(JSONObject().put("type", "r2_bucket").put("name", "BUCKET").put("bucket_name", r2Bucket))
        val meta = JSONObject().put("main_module", "main.js").put("compatibility_date", "2025-06-01")
            .put("bindings", bindings).put("keep_bindings", JSONArray().put("secret_text"))
        val form = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("metadata", null, meta.toString().toRequestBody(json))
        modules.forEach { (file, src) ->
            form.addFormDataPart(file, file, src.toRequestBody("application/javascript+module".toMediaType()))
        }
        log("Uploading Worker $name")
        call("PUT", "/accounts/$account/workers/scripts/$name", form.build())
        log("Enabling workers.dev route")
        call("POST", "/accounts/$account/workers/scripts/$name/subdomain", JSONObject().put("enabled", true).body())
        val sub = call("GET", "/accounts/$account/workers/subdomain").getJSONObject("result").getString("subdomain")
        val url = "https://$name.$sub.workers.dev"
        return Deployed(url, verify(url, log))
    }

    suspend fun attachDomain(account: String, service: String, hostname: String) {
        val labels = hostname.split('.')
        require(labels.size >= 2 && labels.all { it.matches(Regex("[A-Za-z0-9-]+")) }) { "Enter a hostname like app.example.com" }
        var zoneId: String? = null
        for (i in 0..labels.size - 2) {
            val arr = call("GET", "/zones?name=${labels.drop(i).joinToString(".")}").getJSONArray("result")
            if (arr.length() > 0) { zoneId = arr.getJSONObject(0).getString("id"); break }
        }
        requireNotNull(zoneId) { "No zone for $hostname in this Cloudflare account. Add the domain to Cloudflare first." }
        call("PUT", "/accounts/$account/workers/domains", JSONObject()
            .put("hostname", hostname).put("service", service).put("environment", "production").put("zone_id", zoneId).body())
    }

    companion object {
        suspend fun verify(url: String, log: (String) -> Unit): Boolean = withContext(Dispatchers.IO) {
            val client = OkHttpClient()
            repeat(8) { attempt ->
                log("Checking $url (try ${attempt + 1}/8)")
                val code = runCatching {
                    client.newCall(Request.Builder().url(url).build()).execute().use { it.code }
                }.getOrNull()
                if (code != null && code in 200..399) { log("Live: HTTP $code"); return@withContext true }
                log(if (code == null) "Not reachable yet" else "HTTP $code")
                delay(5000)
            }
            false
        }
    }
}
