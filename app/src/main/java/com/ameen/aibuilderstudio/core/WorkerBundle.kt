package com.ameen.aibuilderstudio.core

import java.io.File
import java.util.Base64

/**
 * Bundles a generated site into one Cloudflare Worker ES module:
 * files under public/ are embedded, worker/index.js (optional) handles everything else.
 */
object WorkerBundle {
    const val MAX_ASSET_BYTES = 7L * 1024 * 1024

    fun mime(path: String) = when (path.substringAfterLast('.').lowercase()) {
        "html", "htm" -> "text/html; charset=utf-8"
        "css" -> "text/css; charset=utf-8"
        "js", "mjs" -> "text/javascript; charset=utf-8"
        "json" -> "application/json"
        "svg" -> "image/svg+xml"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "ico" -> "image/x-icon"
        "txt" -> "text/plain; charset=utf-8"
        "xml" -> "application/xml"
        else -> "application/octet-stream"
    }

    /** Returns module name -> source. main.js is the entry point. */
    fun build(projectDir: File): Map<String, String> {
        val pub = File(projectDir, "public")
        val backend = File(projectDir, "worker/index.js")
        require(pub.isDirectory || backend.isFile) { "Project needs a public/ folder or worker/index.js" }
        var total = 0L
        val assets = if (!pub.isDirectory) emptyList() else
            pub.walkTopDown().filter { it.isFile }.sortedBy { it.path }.map { f ->
                total += f.length()
                require(total <= MAX_ASSET_BYTES) { "Static files exceed 7 MB. Deploy with the Pages option instead." }
                val key = "/" + f.relativeTo(pub).invariantSeparatorsPath
                """  ${quote(key)}: [${quote(mime(key))}, "${Base64.getEncoder().encodeToString(f.readBytes())}"],"""
            }.toList()
        val main = buildString {
            if (backend.isFile) appendLine("""import backend from "./index.js";""") else appendLine("const backend = null;")
            appendLine("const ASSETS = {")
            assets.forEach { appendLine(it) }
            appendLine("};")
            append("""
export default {
  async fetch(request, env, ctx) {
    const url = new URL(request.url);
    let p = url.pathname;
    if (p.endsWith("/")) p += "index.html";
    const hit = Object.prototype.hasOwnProperty.call(ASSETS, p) ? ASSETS[p] : null;
    if (hit && (request.method === "GET" || request.method === "HEAD")) {
      const bytes = Uint8Array.from(atob(hit[1]), c => c.charCodeAt(0));
      return new Response(request.method === "HEAD" ? null : bytes, { headers: { "content-type": hit[0] } });
    }
    if (backend) return backend.fetch(request, env, ctx);
    return new Response("Not found", { status: 404 });
  }
};
""")
        }
        return if (backend.isFile) mapOf("main.js" to main, "index.js" to backend.readText()) else mapOf("main.js" to main)
    }

    fun quote(s: String) = buildString {
        append('"')
        for (c in s) when {
            c == '"' || c == '\\' -> append('\\').append(c)
            c < ' ' || c == '\u2028' || c == '\u2029' -> append("\\u%04x".format(c.code))
            else -> append(c)
        }
        append('"')
    }

    fun workerName(projectName: String): String =
        projectName.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(50).trim('-').ifEmpty { "ai-builder-site" }
}
