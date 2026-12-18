package com.ameen.aibuilderstudio.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import com.ameen.aibuilderstudio.ai.Kind
import com.ameen.aibuilderstudio.engine.FileEngine
import com.ameen.aibuilderstudio.ui.*

@Composable
private fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(value, onChange)
        Text(label)
    }
}

@Composable
fun WebsiteBuilderScreen(vm: StudioViewModel, back: () -> Unit, open: (Long) -> Unit) {
    var name by remember { mutableStateOf("") }
    var prompt by remember { mutableStateOf("") }
    var api by remember { mutableStateOf(false) }
    var db by remember { mutableStateOf(false) }
    var login by remember { mutableStateOf(false) }
    var admin by remember { mutableStateOf(false) }
    Page("Website Builder", back) {
        Field(name, { name = it }, "Website name")
        Field(prompt, { prompt = it }, "Describe your website", 5)
        Toggle("Backend and APIs", api) { api = it }
        Toggle("Database (Cloudflare D1)", db) { db = it }
        Toggle("User login", login) { login = it }
        Toggle("Admin panel", admin) { admin = it }
        Action("Generate website", !vm.busy) {
            val extras = listOfNotNull(
                "a backend with API routes".takeIf { api }, "a D1 database with schema.sql".takeIf { db },
                "user signup and login".takeIf { login }, "a protected admin panel".takeIf { admin },
            )
            val full = prompt + if (extras.isEmpty()) "\nStatic frontend only unless the description needs more." else "\nInclude: " + extras.joinToString()
            vm.generate(Kind.WEBSITE, name, if (prompt.isBlank()) "" else full, open)
        }
        Status(vm)
    }
}

@Composable
fun AppBuilderScreen(vm: StudioViewModel, back: () -> Unit, open: (Long) -> Unit) {
    var name by remember { mutableStateOf("") }
    var prompt by remember { mutableStateOf("") }
    var java by remember { mutableStateOf(false) }
    var room by remember { mutableStateOf(false) }
    var auth by remember { mutableStateOf(false) }
    var notify by remember { mutableStateOf(false) }
    Page("Android App Builder", back) {
        Field(name, { name = it }, "App name")
        Field(prompt, { prompt = it }, "Describe your app, its screens and any APIs", 5)
        Toggle("Use Java with Views (default: Kotlin + Compose)", java) { java = it }
        Toggle("Local database (Room)", room) { room = it }
        Toggle("Authentication", auth) { auth = it }
        Toggle("Notifications", notify) { notify = it }
        Action("Generate Android project", !vm.busy) {
            val extras = listOfNotNull(
                (if (java) "Java with Android Views" else "Kotlin with Jetpack Compose"),
                "Room database".takeIf { room }, "authentication".takeIf { auth }, "notifications".takeIf { notify },
            )
            vm.generate(Kind.ANDROID, name, if (prompt.isBlank()) "" else "App name: $name\n$prompt\nInclude: ${extras.joinToString()}", open)
        }
        Status(vm)
    }
}

@Composable
fun FileMakerScreen(vm: StudioViewModel, back: () -> Unit, open: (Long) -> Unit) {
    var name by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var prompt by remember { mutableStateOf("") }
    var format by remember { mutableStateOf("pdf") }
    var menu by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.import(uri, Kind.FILES, open)
    }
    Page("File Maker", back) {
        Text("Create a file from your own text", style = MaterialTheme.typography.titleSmall)
        Field(name, { name = it }, "File name (without extension)")
        OutlinedButton(onClick = { menu = true }) { Text("Format: .$format ▾") }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            FileEngine.formats.forEach { f ->
                DropdownMenuItem(text = { Text(".$f") }, onClick = { format = f; menu = false })
            }
        }
        val hint = when (format) {
            "xlsx", "csv" -> "Rows on new lines, columns separated by commas"
            "pptx" -> "First line = slide title. Separate slides with a line containing ---"
            "docx" -> "Content. Start a line with # for a heading"
            else -> "Content"
        }
        Field(text, { text = it }, hint, 7)
        Action("Create .$format", !vm.busy) { vm.makeFile(name, format, text, open) }
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        Text("Or let AI write text and code files", style = MaterialTheme.typography.titleSmall)
        Field(prompt, { prompt = it }, "Describe the files you need", 3)
        Action("Generate with AI", !vm.busy) { vm.generate(Kind.FILES, name, prompt, open) }
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        Text("Or open a file to preview, convert or extract", style = MaterialTheme.typography.titleSmall)
        Action("Import a file", !vm.busy) { picker.launch(arrayOf("*/*")) }
        Status(vm)
    }
}

@Composable
fun ModStudioScreen(vm: StudioViewModel, back: () -> Unit, open: (Long) -> Unit) {
    var owned by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.import(uri, Kind.MOD, open)
    }
    Page("MOD Studio", back) {
        Text("Import an APK or a project ZIP to inspect its files and manifest, edit text files, replace images and icons, and export or rebuild it.")
        Text("Compiled resources inside an APK are binary. For layout, theme or code changes, import the source ZIP.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Toggle("I own these files or have permission to modify them, and I won't bypass licenses or security protections", owned) { owned = it }
        Action("Import APK or ZIP", owned && !vm.busy) { picker.launch(arrayOf("*/*")) }
        Status(vm)
    }
}
