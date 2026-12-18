package com.ameen.aibuilderstudio.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ameen.aibuilderstudio.data.Project
import com.ameen.aibuilderstudio.security.SecretStore
import com.ameen.aibuilderstudio.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

private fun date(t: Long): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(t))

@Composable
fun HostingScreen(vm: StudioViewModel, back: () -> Unit, openCredentials: () -> Unit) {
    var bucket by remember { mutableStateOf("") }
    var worker by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("") }
    Page("Hosting Dashboard", back) {
        Text("AI provider keys are managed in API Manager. Configure Cloudflare deployment and remote build credentials here:")
        OutlinedButton(onClick = openCredentials, modifier = Modifier.fillMaxWidth()) { Text("Hosting credentials") }
        Action("Connect Cloudflare account", !vm.busy) { vm.connectCloudflare() }
        vm.accounts.forEach { a ->
            OutlinedButton(onClick = { vm.selectAccount(a) }, enabled = !vm.busy, modifier = Modifier.fillMaxWidth()) { Text(a.name) }
        }
        Action("List D1 databases and R2 buckets", !vm.busy) { vm.listResources() }
        HorizontalDivider()
        Text("R2 storage", style = MaterialTheme.typography.titleSmall)
        Field(bucket, { bucket = it }, "New bucket name")
        Action("Create bucket", !vm.busy && bucket.isNotBlank()) { vm.createBucket(bucket) }
        HorizontalDivider()
        Text("Custom domain for a Worker", style = MaterialTheme.typography.titleSmall)
        Field(worker, { worker = it }, "Worker name")
        Field(host, { host = it }, "Hostname, e.g. app.example.com")
        Action("Connect domain", !vm.busy && worker.isNotBlank() && host.isNotBlank()) { vm.attachDomain(worker, host) }
        Status(vm)
    }
}

@Composable
fun BuildHistoryScreen(vm: StudioViewModel, back: () -> Unit) {
    val builds by vm.dao.builds().collectAsStateWithLifecycle(emptyList())
    var pending by remember { mutableStateOf<File?>(null) }
    var expanded by remember { mutableStateOf(-1L) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val f = pending
        if (uri != null && f != null) vm.export(Project(name = f.name, type = "FILES"), uri, f)
    }
    Page("Build History", back) {
        Status(vm)
        if (builds.isEmpty()) Text("No builds yet.")
        builds.forEach { b ->
            Card(onClick = { expanded = if (expanded == b.id) -1L else b.id }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text("${b.projectName} · ${b.kind.uppercase()} · ${b.status}", color = if (b.status == "SUCCESS") Green else MaterialTheme.colorScheme.error)
                    Text(date(b.createdAt), style = MaterialTheme.typography.bodySmall)
                    b.artifactPath?.let { path ->
                        TextButton(onClick = { val f = File(path); pending = f; save.launch(f.name.substringAfter('-')) }) { Text("Save file to phone") }
                    }
                    if (expanded == b.id) SelectionContainer {
                        Text(b.log.takeLast(12_000), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
fun DeploymentHistoryScreen(vm: StudioViewModel, back: () -> Unit) {
    val items by vm.dao.deployments().collectAsStateWithLifecycle(emptyList())
    val uri = LocalUriHandler.current
    var expanded by remember { mutableStateOf(-1L) }
    Page("Deployment History", back) {
        Status(vm)
        if (items.isEmpty()) Text("No deployments yet.")
        items.forEach { d ->
            Card(onClick = { expanded = if (expanded == d.id) -1L else d.id }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text("${d.projectName} · ${d.target} · ${d.status}", color = if (d.status == "VERIFIED") Green else MaterialTheme.colorScheme.error)
                    Text(date(d.createdAt), style = MaterialTheme.typography.bodySmall)
                    Row {
                        if (d.url.isNotBlank()) TextButton(onClick = { uri.openUri(d.url) }) { Text("Open site") }
                        if (d.status != "FAILED") TextButton(onClick = { vm.rollback(d) }, enabled = !vm.busy) { Text("Roll back to this") }
                    }
                    if (expanded == d.id) SelectionContainer {
                        Text(d.log, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun SecretField(value: String, onChange: (String) -> Unit, label: String) {
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), label = { Text(label) },
        singleLine = true, visualTransformation = PasswordVisualTransformation())
}

@Composable
fun SettingsScreen(vm: StudioViewModel, back: () -> Unit) {
    var loaded by remember { mutableStateOf(false) }
    var buildUrl by remember { mutableStateOf("") }
    var cfToken by remember { mutableStateOf("") }
    var buildToken by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        buildUrl = vm.setting("build_url")
        withContext(Dispatchers.IO) {
            cfToken = vm.secrets.get(SecretStore.CF_TOKEN)
            buildToken = vm.secrets.get(SecretStore.BUILD_TOKEN)
        }
        loaded = true
    }
    Page("Settings", back) {
        Text("Keys are encrypted with the Android Keystore and stay on this phone.", style = MaterialTheme.typography.bodySmall)
        Text("Cloudflare", style = MaterialTheme.typography.titleSmall)
        SecretField(cfToken, { cfToken = it }, "Cloudflare API token")
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        Text("Remote build server", style = MaterialTheme.typography.titleSmall)
        Field(buildUrl, { buildUrl = it }, "Server URL (https://…)")
        SecretField(buildToken, { buildToken = it }, "Server token")
        Action("Save", loaded && !vm.busy) {
            vm.saveSettings(
                mapOf("build_url" to buildUrl),
                mapOf(SecretStore.CF_TOKEN to cfToken, SecretStore.BUILD_TOKEN to buildToken),
            )
        }
        Status(vm)
    }
}

@Composable
fun HelpScreen(back: () -> Unit) {
    Page("Help", back) {
        listOf(
            "1. Add AI providers" to "Open API Manager, add or edit a provider, enter its endpoint, model and API key, then tap Save all API settings. The saved providers power AI generation in all studios.",
            "2. Build a website" to "Website Builder → describe it → Generate. Open the project to preview, edit and deploy.",
            "3. Host it" to "Create a Cloudflare API token with Workers Scripts: Edit, D1: Edit, Workers R2 Storage: Edit and Account Settings: Read. Save it in Settings, then Hosting Dashboard → Connect. Custom domains also need Zone: Read and Workers Routes: Edit.",
            "4. Build an APK" to "Run the server in the build-server folder on a computer or VPS, put it behind HTTPS, then enter its URL and token in Settings.",
            "5. Make documents" to "File Maker creates PDF, DOCX, XLSX, PPTX, ZIP and text or code files on the phone. No API key needed.",
            "6. MOD Studio" to "Only for files you own or may modify. A modified APK must be re-signed before Android will install it, and it won't install as an update over the original app.",
            "Deployment status" to "VERIFIED means the live URL answered. UNVERIFIED means Cloudflare accepted the upload but the URL hasn't answered yet. Rolling back redeploys saved files; database contents don't change.",
        ).forEach { (title, body) ->
            Text(title, style = MaterialTheme.typography.titleSmall, color = Green)
            Text(body, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
