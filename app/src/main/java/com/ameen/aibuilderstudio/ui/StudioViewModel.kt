package com.ameen.aibuilderstudio.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ameen.aibuilderstudio.StudioApp
import com.ameen.aibuilderstudio.ai.AiEngine
import com.ameen.aibuilderstudio.ai.Kind
import com.ameen.aibuilderstudio.ai.ApiManagerProvider
import com.ameen.aibuilderstudio.ai.ApiProviderConfig
import org.json.JSONArray
import com.ameen.aibuilderstudio.core.GenFile
import com.ameen.aibuilderstudio.core.Office
import com.ameen.aibuilderstudio.core.WorkerBundle
import com.ameen.aibuilderstudio.core.Zips
import com.ameen.aibuilderstudio.data.*
import com.ameen.aibuilderstudio.engine.FileEngine
import com.ameen.aibuilderstudio.engine.ModEngine
import com.ameen.aibuilderstudio.net.*
import com.ameen.aibuilderstudio.security.SecretStore
import kotlinx.coroutines.*
import java.io.File

class StudioViewModel(app: Application) : AndroidViewModel(app) {
    private val studio = app as StudioApp
    val dao = studio.db.dao()
    val ws = studio.workspace
    val secrets = studio.secrets

    var busy by mutableStateOf(false); private set
    var log by mutableStateOf(""); private set
    /** Incremented whenever project files change, so screens re-read the disk. */
    var revision by mutableIntStateOf(0); private set
    private var job: Job? = null

    private fun note(line: String) {
        viewModelScope.launch(Dispatchers.Main) { log += line + "\n" }
    }

    private fun task(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        log = ""
        job = viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                note("Cancelled.")
                throw e
            } catch (e: Exception) {
                note("Error: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                busy = false
                revision++
            }
        }
    }

    fun cancel() { job?.cancel() }

    suspend fun setting(key: String, default: String = "") = dao.pref(key) ?: default
    fun saveSettings(values: Map<String, String>, secretValues: Map<String, String>) = task {
        values.forEach { (k, v) -> dao.setPref(Preference(k, v.trim())) }
        withContext(Dispatchers.IO) { secretValues.forEach { (k, v) -> secrets.put(k, v) } }
        note("Settings saved.")
    }

    private suspend fun engine(): AiEngine {
        val saved = JSONArray(setting("api_provider_entries", "[]"))
        val configs = (0 until saved.length()).mapNotNull { index ->
            runCatching {
                val item = saved.getJSONObject(index)
                val id = item.getString("id")
                ApiProviderConfig(
                    id = id,
                    name = item.optString("name", id),
                    endpoint = item.optString("endpoint"),
                    model = item.optString("model"),
                    apiKey = secrets.get("api_key_$id"),
                )
            }.getOrNull()
        }.filter { it.apiKey.isNotBlank() }
        val selected = if (setting("api_auto_select", "true") == "true") configs else configs.take(1)
        return AiEngine(ApiManagerProvider(selected))
    }

    private suspend fun index(id: Long) = withContext(Dispatchers.IO) { dao.replaceFiles(id, ws.meta(id)) }

    fun generate(kind: Kind, name: String, prompt: String, onCreated: (Long) -> Unit) = task {
        require(name.isNotBlank()) { "Give the project a name" }
        require(prompt.isNotBlank()) { "Describe what you want to build" }
        val files = engine().generate(kind, prompt, log = ::note)
        val id = dao.insert(Project(name = name.trim(), type = kind.name))
        withContext(Dispatchers.IO) { ws.write(id, files) }
        index(id)
        note("Project created.")
        onCreated(id)
    }

    private fun textFiles(id: Long): List<GenFile> = ws.list(id).mapNotNull { path ->
        val f = ws.file(id, path)
        val ext = path.substringAfterLast('.').lowercase()
        if (f.length() > 200_000 || ext !in TEXT_TYPES) null else GenFile(path, f.readText())
    }

    fun refine(project: Project, prompt: String) = task {
        require(prompt.isNotBlank()) { "Describe the change you want" }
        val existing = withContext(Dispatchers.IO) { textFiles(project.id) }
        val files = engine().generate(Kind.valueOf(project.type), prompt, existing, ::note)
        withContext(Dispatchers.IO) { ws.write(project.id, files) }
        index(project.id)
        note("Updated ${files.size} file(s).")
    }

    fun saveText(id: Long, path: String, text: String) = task {
        withContext(Dispatchers.IO) { ws.write(id, path, text.toByteArray()) }
        index(id)
        note("Saved $path")
    }

    fun deleteProject(id: Long, done: () -> Unit) = task {
        withContext(Dispatchers.IO) { ws.delete(id) }
        dao.deleteProject(id)
        done()
    }

    fun makeFile(name: String, format: String, text: String, onCreated: (Long) -> Unit) = task {
        require(name.isNotBlank() && !name.contains('/')) { "Enter a file name without slashes" }
        val bytes = withContext(Dispatchers.Default) { FileEngine.create(name.trim(), format, text) }
        val id = dao.insert(Project(name = "${name.trim()}.$format", type = Kind.FILES.name))
        withContext(Dispatchers.IO) { ws.write(id, "${name.trim()}.$format", bytes) }
        index(id)
        onCreated(id)
    }

    fun convert(id: Long, path: String, format: String) = task {
        val text = withContext(Dispatchers.IO) {
            val f = ws.file(id, path)
            when (path.substringAfterLast('.').lowercase()) {
                "docx", "xlsx", "pptx" -> Office.extractText(f.readBytes())
                in TEXT_TYPES -> f.readText()
                else -> error("Text can't be read from this file type")
            }
        }
        val input = if (format == "xlsx" && !path.endsWith(".csv", true))
            text.lines().joinToString("\n") { line -> line.split('\t').joinToString(",") { "\"" + it.replace("\"", "\"\"") + "\"" } }
        else text
        val base = path.substringBeforeLast('.')
        withContext(Dispatchers.IO) { ws.write(id, "$base-converted.$format", FileEngine.create(File(base).name, format, input)) }
        index(id)
        note("Created $base-converted.$format")
    }

    fun extractZip(id: Long, path: String) = task {
        val n = withContext(Dispatchers.IO) {
            ws.file(id, path).inputStream().use { Zips.unzip(it, File(ws.dir(id), path.substringBeforeLast('.') + "-extracted")) }
        }
        index(id)
        note("Extracted $n file(s).")
    }

    fun import(uri: Uri, kind: Kind, onCreated: (Long) -> Unit) = task {
        val resolver = studio.contentResolver
        var name = "import"
        resolver.query(uri, null, null, null, null)?.use { c ->
            val col = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (col >= 0 && c.moveToFirst()) name = c.getString(col).replace('/', '_').replace('\\', '_').replace(':', '_')
        }
        val id = dao.insert(Project(name = name, type = kind.name))
        try {
            withContext(Dispatchers.IO) {
                resolver.openInputStream(uri).use { input ->
                    requireNotNull(input) { "Can't open that file" }
                    if (kind == Kind.MOD) {
                        require(name.endsWith(".apk", true) || name.endsWith(".zip", true)) { "Choose an .apk or .zip file" }
                        Zips.unzip(input, ws.dir(id))
                    } else ws.write(id, name, input.readBytes())
                }
            }
        } catch (e: Exception) {
            withContext(NonCancellable + Dispatchers.IO) { ws.delete(id); dao.deleteProject(id) }
            throw e
        }
        index(id)
        onCreated(id)
    }

    fun replaceFile(id: Long, path: String, uri: Uri) = task {
        withContext(Dispatchers.IO) {
            val bytes = studio.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Can't open that file")
            ws.write(id, path, bytes)
        }
        index(id)
        note("Replaced $path")
    }

    fun export(project: Project, uri: Uri, file: File? = null) = task {
        withContext(Dispatchers.IO) {
            studio.contentResolver.openOutputStream(uri, "wt").use { out ->
                requireNotNull(out) { "Can't write to that location" }
                when {
                    file != null -> file.inputStream().use { it.copyTo(out) }
                    project.type == Kind.MOD.name -> ModEngine.pack(ws.dir(project.id), out, apk = project.name.endsWith(".apk", true))
                    else -> Zips.zipDir(ws.dir(project.id), out)
                }
            }
        }
        note("Export complete.")
    }

    fun build(project: Project, type: String, autoRepair: Boolean) = task {
        val server = BuildServer(setting("build_url"), secrets.get(SecretStore.BUILD_TOKEN))
        val attempts = if (autoRepair && type != "sign") 3 else 1
        for (attempt in 1..attempts) {
            val zip = File(studio.cacheDir, "upload-${project.id}.zip")
            val result = try {
                withContext(Dispatchers.IO) {
                    zip.outputStream().use {
                        if (type == "sign") ModEngine.pack(ws.dir(project.id), it, apk = true) else Zips.zipDir(ws.dir(project.id), it)
                    }
                }
                server.run(type, zip, ws.outputs(project.id), log = ::note)
            } finally {
                zip.delete()
            }
            dao.insert(BuildRecord(projectId = project.id, projectName = project.name, kind = type,
                status = if (result.success) "SUCCESS" else "FAILED", log = result.log.takeLast(60_000),
                artifactPath = result.artifact?.absolutePath))
            if (result.success) { note("Build succeeded. Save the file from Build History."); break }
            note(result.log.takeLast(3000))
            if (attempt == attempts) { note("Build failed. Full log is in Build History."); break }
            note("Build failed. Asking AI to repair (attempt $attempt)…")
            val files = withContext(Dispatchers.IO) { textFiles(project.id) }
            val fixed = engine().generate(Kind.ANDROID, "The build failed. Fix the cause. End of the build log:\n" + result.log.takeLast(15_000), files, ::note)
            withContext(Dispatchers.IO) { ws.write(project.id, fixed) }
            index(project.id)
        }
    }

    fun deploy(project: Project, target: String, adminPassword: String, r2: String) = task {
        val account = setting("cf_account")
        require(account.isNotBlank()) { "Connect your Cloudflare account on the Hosting screen first" }
        val name = WorkerBundle.workerName(project.name)
        val snapshot = File(ws.outputs(project.id), "deploy-${System.currentTimeMillis()}.zip")
        withContext(Dispatchers.IO) { snapshot.outputStream().use { Zips.zipDir(ws.dir(project.id), it) } }
        ship(project.id, project.name, name, target, snapshot, adminPassword, r2)
    }

    fun rollback(record: DeploymentRecord) = task {
        val snapshot = File(record.snapshotPath)
        require(snapshot.isFile) { "The snapshot for this deployment no longer exists" }
        note("Redeploying the saved version. Database contents are not rolled back.")
        ship(record.projectId, record.projectName, WorkerBundle.workerName(record.projectName), record.target, snapshot, "", "")
    }

    private suspend fun ship(id: Long, projectName: String, name: String, target: String, snapshot: File, admin: String, r2: String) {
        val lines = StringBuilder()
        val logger: (String) -> Unit = { synchronized(lines) { lines.appendLine(it) }; note(it) }
        val token = secrets.get(SecretStore.CF_TOKEN)
        val account = setting("cf_account")
        try {
            val result = if (target == "pages") {
                val res = BuildServer(setting("build_url"), secrets.get(SecretStore.BUILD_TOKEN)).run(
                    "pages", snapshot, ws.outputs(id),
                    mapOf("x-cf-token" to token, "x-cf-account" to account, "x-project" to name), logger)
                check(res.success && res.url.startsWith("https://")) { "Pages deployment failed:\n" + res.log.takeLast(2500) }
                Deployed(res.url, Cloudflare.verify(res.url, logger))
            } else {
                val dir = File(studio.cacheDir, "deploy-$id")
                try {
                    withContext(Dispatchers.IO) {
                        dir.deleteRecursively()
                        snapshot.inputStream().use { Zips.unzip(it, dir) }
                    }
                    Cloudflare(token).deployWorker(account, name, dir, admin, r2, logger)
                } finally {
                    dir.deleteRecursively()
                }
            }
            logger(if (result.verified) "Deployed and verified: ${result.url}" else "Uploaded, but ${result.url} has not answered successfully yet. Not marked as verified.")
            dao.insert(DeploymentRecord(projectId = id, projectName = projectName, target = target,
                status = if (result.verified) "VERIFIED" else "UNVERIFIED", url = result.url, log = lines.toString(), snapshotPath = snapshot.absolutePath))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            dao.insert(DeploymentRecord(projectId = id, projectName = projectName, target = target,
                status = "FAILED", url = "", log = lines.toString() + "Error: ${e.message}", snapshotPath = snapshot.absolutePath))
            throw e
        }
    }

    var accounts by mutableStateOf<List<Account>>(emptyList()); private set

    fun connectCloudflare() = task {
        accounts = Cloudflare(secrets.get(SecretStore.CF_TOKEN)).accounts()
        note(if (accounts.isEmpty()) "Token works but no accounts are visible to it." else "Connected. Pick an account below.")
    }

    fun selectAccount(a: Account) = task {
        dao.setPref(Preference("cf_account", a.id))
        note("Using account: ${a.name}")
    }

    fun listResources() = task {
        val cf = Cloudflare(secrets.get(SecretStore.CF_TOKEN))
        val account = setting("cf_account")
        note("D1 databases: " + cf.listD1(account).ifEmpty { listOf("none") }.joinToString())
        note("R2 buckets: " + cf.listR2(account).ifEmpty { listOf("none") }.joinToString())
    }

    fun createBucket(name: String) = task {
        Cloudflare(secrets.get(SecretStore.CF_TOKEN)).createR2(setting("cf_account"), name.trim())
        note("Created R2 bucket $name")
    }

    fun attachDomain(worker: String, host: String) = task {
        Cloudflare(secrets.get(SecretStore.CF_TOKEN)).attachDomain(setting("cf_account"), worker.trim(), host.trim())
        note("Cloudflare accepted $host for $worker. DNS and the certificate can take a few minutes.")
    }

    companion object {
        val TEXT_TYPES = setOf("txt", "md", "csv", "json", "xml", "html", "htm", "css", "js", "mjs", "ts", "kt", "kts",
            "java", "py", "sql", "gradle", "properties", "toml", "yml", "yaml", "svg", "pro", "smali")
    }
}
