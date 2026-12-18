package com.ameen.aibuilderstudio.ai

import com.ameen.aibuilderstudio.core.FileProtocol
import com.ameen.aibuilderstudio.core.GenFile
import org.json.JSONArray
import org.json.JSONObject
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory

enum class Kind(val label: String) { WEBSITE("Website"), ANDROID("Android app"), FILES("Files"), MOD("MOD") }

/** Shared engine: prompt -> plan + files -> validate -> repair. */
class AiEngine(private val provider: AiProvider) {
    suspend fun generate(
        kind: Kind,
        instruction: String,
        existing: List<GenFile> = emptyList(),
        log: (String) -> Unit,
    ): List<GenFile> {
        log(if (existing.isEmpty()) "Planning and generating files…" else "Reading ${existing.size} files and applying changes…")
        val context = buildString {
            append(instruction)
            if (existing.isNotEmpty()) {
                append("\n\nCurrent project files. Return every file you change, in full. Unreturned files stay as they are.\n")
                existing.forEach { append("<<<FILE ${it.path}>>>\n${it.content}\n<<<END>>>\n") }
            }
        }
        require(context.length < 600_000) { "Project is too large to send to the model in one request" }
        var reported = 0
        val progress: (Int) -> Unit = { n -> if (n - reported >= 4000) { reported = n; log("Received ${n / 1000}k characters…") } }
        var files = FileProtocol.parse(provider.complete(system(kind), context, progress))
        require(files.isNotEmpty()) { "The model returned no files. Try a more specific prompt." }
        repeat(2) { round ->
            val problems = validate(files)
            if (problems.isEmpty()) { log("Validated ${files.size} files."); return files }
            log("Found ${problems.size} problem(s). Automatic repair ${round + 1}/2…")
            reported = 0
            val fix = buildString {
                append("Fix these validation errors and return the corrected files in full:\n")
                problems.forEach { append("- $it\n") }
                files.forEach { append("<<<FILE ${it.path}>>>\n${it.content}\n<<<END>>>\n") }
            }
            val fixed = FileProtocol.parse(provider.complete(system(kind), fix, progress))
            files = (files.associateBy { it.path } + fixed.associateBy { it.path }).values.toList()
        }
        val left = validate(files)
        require(left.isEmpty()) { "Automatic repair could not fix:\n" + left.joinToString("\n") }
        return files
    }

    private fun validate(files: List<GenFile>): List<String> = files.mapNotNull { f ->
        try {
            when (f.path.substringAfterLast('.').lowercase()) {
                "json" -> f.content.trim().let { if (it.startsWith("[")) JSONArray(it) else JSONObject(it) }
                "xml" -> DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(InputSource(StringReader(f.content.trim())))
            }
            if (f.content.isBlank()) "${f.path}: file is empty" else null
        } catch (e: Exception) {
            "${f.path}: ${e.message}"
        }
    }

    private fun system(kind: Kind): String {
        val format = """
You are the code generation engine of AI Builder Studio. Output complete, working files and nothing else.
Format every file exactly as:
<<<FILE relative/path.ext>>>
full file content
<<<END>>>
Never use placeholders, TODOs or abbreviated code. Never include real secrets or API keys. Include a README.md for new projects.
"""
        return format + when (kind) {
            Kind.WEBSITE -> """
Build a website for Cloudflare Workers with this layout:
- public/ holds the static frontend (index.html plus css/js), self-contained, mobile friendly, under 5 MB.
- worker/index.js only if a backend is needed: a single ES module with no imports, `export default { async fetch(request, env) {} }`, serving routes under /api/.
- schema.sql only if a database is needed: idempotent SQLite (CREATE ... IF NOT EXISTS). The D1 binding is env.DB.
- Login: hash passwords with WebCrypto PBKDF2 and a random salt, HttpOnly Secure SameSite=Strict session cookies, parameterized SQL.
- Admin areas must check env.ADMIN_PASSWORD (a secret binding) on the server and refuse access if it is unset.
"""
            Kind.ANDROID -> """
Build a complete Gradle Android project (Kotlin DSL) that builds with `gradle assembleDebug` on Gradle 8.11 and JDK 17:
AGP 8.7.3, Kotlin 2.0.21, compileSdk 35, minSdk 26. Use Jetpack Compose unless the user asks for Java or Views.
Include settings.gradle.kts, build files, gradle.properties with android.useAndroidX=true, the manifest, sources, resources,
an adaptive vector app icon and a splash theme. Add Room, auth, notifications or API code when requested. No binary files and no Gradle wrapper.
"""
            Kind.FILES -> "Create the requested text-based files (txt, md, csv, json, xml, html, css, js, kt, java, py)."
            Kind.MOD -> "The user has confirmed they own or may modify this project. Make only the requested changes to its source or resources. Refuse to remove license checks, DRM, payments or security protections."
        }
    }
}
