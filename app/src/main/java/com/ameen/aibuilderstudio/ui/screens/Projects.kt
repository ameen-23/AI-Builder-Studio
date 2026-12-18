package com.ameen.aibuilderstudio.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ameen.aibuilderstudio.ai.Kind
import com.ameen.aibuilderstudio.core.Office
import com.ameen.aibuilderstudio.core.WorkerBundle
import com.ameen.aibuilderstudio.data.Project
import com.ameen.aibuilderstudio.engine.ModEngine
import com.ameen.aibuilderstudio.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File

@Composable
fun ProjectsScreen(vm: StudioViewModel, back: () -> Unit, open: (Long) -> Unit) {
    val projects by vm.dao.projects().collectAsStateWithLifecycle(emptyList())
    Page("My Projects", back) {
        if (projects.isEmpty()) Text("No projects yet. Create one from any of the four builders.")
        projects.forEach { p ->
            Card(onClick = { open(p.id) }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text(p.name, style = MaterialTheme.typography.titleMedium)
                    Text(Kind.valueOf(p.type).label, style = MaterialTheme.typography.bodySmall, color = Purple)
                }
            }
        }
    }
}

@Composable
fun ProjectScreen(vm: StudioViewModel, id: Long, back: () -> Unit, preview: (Long) -> Unit) {
    val project by produceState<Project?>(null, id) { value = vm.dao.project(id) }
    val p = project ?: return
    var selected by remember { mutableStateOf<String?>(null) }
    val current = selected
    if (current != null) { FileScreen(vm, p, current) { selected = null }; return }

    val files by produceState(emptyList<String>(), id, vm.revision) { value = withContext(Dispatchers.IO) { vm.ws.list(id) } }
    var prompt by remember { mutableStateOf("") }
    var admin by remember { mutableStateOf("") }
    var bucket by remember { mutableStateOf("") }
    var autoRepair by remember { mutableStateOf(true) }
    var confirmDelete by remember { mutableStateOf(false) }
    val isApk = p.type == Kind.MOD.name && p.name.endsWith(".apk", true)
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) vm.export(p, uri)
    }
    Page(p.name, back) {
        Status(vm)
        val idle = !vm.busy
        if (!isApk) {
            Field(prompt, { prompt = it }, "Ask AI to change this project", 3)
            Action("Apply with AI", idle) { vm.refine(p, prompt) }
        }
        when (p.type) {
            Kind.WEBSITE.name -> {
                Action("Preview website") { preview(id) }
                Field(admin, { admin = it }, "Admin password to set as a secret (optional)")
                Field(bucket, { bucket = it }, "Existing R2 bucket to bind (optional)")
                Action("Deploy / redeploy to Cloudflare Workers", idle) { vm.deploy(p, "workers", admin, bucket) }
                Action("Deploy to Cloudflare Pages (uses build server)", idle) { vm.deploy(p, "pages", "", "") }
            }
            Kind.ANDROID.name, Kind.MOD.name -> {
                if (isApk) {
                    Action("Sign APK on build server", idle) { vm.build(p, "sign", false) }
                } else {
                    Row {
                        Checkbox(autoRepair, { autoRepair = it })
                        Text("If the build fails, let AI repair it (up to 2 times)", Modifier.padding(top = 12.dp))
                    }
                    Action("Build APK", idle) { vm.build(p, "apk", autoRepair) }
                    Action("Build AAB", idle) { vm.build(p, "aab", autoRepair) }
                }
            }
        }
        OutlinedButton(
            onClick = { export.launch(if (isApk) "modified-unsigned.apk" else WorkerBundle.workerName(p.name) + ".zip") },
            enabled = idle, modifier = Modifier.fillMaxWidth(),
        ) { Text(if (isApk) "Export modified APK (unsigned)" else "Export project ZIP") }
        Text("Files (${files.size})", style = MaterialTheme.typography.titleSmall)
        files.take(500).forEach { path ->
            Card(onClick = { selected = path }, modifier = Modifier.fillMaxWidth()) {
                Text(path, Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
            }
        }
        if (files.size > 500) Text("Showing the first 500 files.")
        TextButton(onClick = { confirmDelete = true }, enabled = idle) { Text("Delete project", color = MaterialTheme.colorScheme.error) }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete ${p.name}?") },
        text = { Text("This removes its files from this phone. Anything already deployed stays online.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; vm.deleteProject(id, back) }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Keep") } },
    )
}

private sealed interface Loaded {
    data class TextFile(val text: String) : Loaded
    data class ReadOnly(val text: String) : Loaded
    data class Pictures(val pages: List<Bitmap>) : Loaded
    data class Other(val message: String) : Loaded
}

private fun load(file: File, path: String): Loaded = try {
    val ext = path.substringAfterLast('.').lowercase()
    when {
        path == "AndroidManifest.xml" -> ModEngine.manifestText(file).let { text ->
            if (file.readBytes().firstOrNull() == 3.toByte()) Loaded.ReadOnly(text) else Loaded.TextFile(text)
        }
        ext in StudioViewModel.TEXT_TYPES && file.length() < 1_000_000 -> Loaded.TextFile(file.readText())
        ext in setOf("docx", "xlsx", "pptx") -> Loaded.ReadOnly(Office.extractText(file.readBytes()))
        ext in setOf("png", "jpg", "jpeg", "webp", "gif") ->
            BitmapFactory.decodeFile(file.path)?.let { Loaded.Pictures(listOf(it)) } ?: Loaded.Other("This image can't be decoded.")
        ext == "pdf" -> PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { r ->
            Loaded.Pictures(List(minOf(r.pageCount, 10)) { i ->
                r.openPage(i).use { page ->
                    Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888).also {
                        it.eraseColor(AColor.WHITE)
                        page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                }
            })
        }
        else -> Loaded.Other("No preview for this file type (${file.length()} bytes). You can replace or export it.")
    }
} catch (e: Exception) {
    Loaded.Other("Can't open this file: ${e.message}")
}

@Composable
private fun FileScreen(vm: StudioViewModel, p: Project, path: String, back: () -> Unit) {
    androidx.activity.compose.BackHandler(onBack = back)
    val file = remember(path) { vm.ws.file(p.id, path) }
    val loaded by produceState<Loaded?>(null, path, vm.revision) { value = withContext(Dispatchers.IO) { load(file, path) } }
    var menu by remember { mutableStateOf(false) }
    val replace = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.replaceFile(p.id, path, uri)
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) vm.export(p, uri, file)
    }
    Page(path.substringAfterLast('/'), back) {
        Status(vm)
        when (val l = loaded) {
            null -> CircularProgressIndicator()
            is Loaded.TextFile -> {
                var text by remember(l) { mutableStateOf(l.text) }
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().heightIn(min = 240.dp, max = 520.dp))
                Action("Save changes", !vm.busy) { vm.saveText(p.id, path, text) }
            }
            is Loaded.ReadOnly -> Text(l.text)
            is Loaded.Pictures -> l.pages.forEach {
                Image(it.asImageBitmap(), null, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
            }
            is Loaded.Other -> Text(l.message)
        }
        OutlinedButton(onClick = { save.launch(path.substringAfterLast('/')) }, modifier = Modifier.fillMaxWidth()) { Text("Save to phone") }
        OutlinedButton(onClick = { replace.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) { Text("Replace with another file") }
        if (path.endsWith(".zip", true)) Action("Extract ZIP", !vm.busy) { vm.extractZip(p.id, path) }
        val ext = path.substringAfterLast('.').lowercase()
        if (ext in StudioViewModel.TEXT_TYPES || ext in setOf("docx", "xlsx", "pptx")) {
            OutlinedButton(onClick = { menu = true }, enabled = !vm.busy, modifier = Modifier.fillMaxWidth()) { Text("Convert to…") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                listOf("pdf", "docx", "xlsx", "pptx", "txt").forEach { f ->
                    DropdownMenuItem(text = { Text(".$f") }, onClick = { menu = false; vm.convert(p.id, path, f) })
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PreviewScreen(vm: StudioViewModel, id: Long, back: () -> Unit) {
    val root = remember(id) { File(vm.ws.dir(id), "public").canonicalFile }
    Scaffold(topBar = {
        TopAppBar(title = { Text("Preview (frontend only)") }, navigationIcon = { TextButton(onClick = back) { Text("‹ Back") } })
    }) { pad ->
        AndroidView(
            modifier = Modifier.padding(pad).fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                            val url = request.url
                            if (url.host != "preview.invalid") return null
                            var path = url.path.orEmpty()
                            if (path.isEmpty() || path.endsWith("/")) path += "index.html"
                            val f = File(root, path.trimStart('/')).canonicalFile
                            if (!f.path.startsWith(root.path + File.separator) || !f.isFile)
                                return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), ByteArrayInputStream("Not found".toByteArray()))
                            return WebResourceResponse(WorkerBundle.mime(f.name).substringBefore(';'), "utf-8", f.inputStream())
                        }
                    }
                    loadUrl("https://preview.invalid/")
                }
            },
            onRelease = { it.destroy() },
        )
    }
}
