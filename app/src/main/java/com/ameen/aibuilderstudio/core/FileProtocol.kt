package com.ameen.aibuilderstudio.core

data class GenFile(val path: String, val content: String)

/** Wire format between the AI model and the app: <<<FILE path>>> ... <<<END>>> */
object FileProtocol {
    private val START = Regex("""^<<<FILE\s+(.+?)>>>\s*$""")
    private const val END = "<<<END>>>"

    fun parse(text: String): List<GenFile> {
        val out = LinkedHashMap<String, GenFile>()
        var path: String? = null
        val body = StringBuilder()
        for (line in text.replace("\r\n", "\n").split("\n")) {
            if (path == null) {
                START.find(line)?.let { path = safePath(it.groupValues[1]); body.clear() }
            } else if (line.trim() == END) {
                out[path!!] = GenFile(path!!, body.toString())
                path = null
            } else {
                require(!START.matches(line)) { "File '$path' was not closed before the next file began" }
                body.append(line).append('\n')
            }
        }
        require(path == null) { "AI output was cut off inside '$path'" }
        return out.values.toList()
    }

    fun safePath(raw: String): String {
        val p = raw.trim().replace('\\', '/')
        require(p.isNotEmpty() && !p.startsWith("/") && !p.contains(':') && !p.contains('\u0000')) { "Unsafe path: $raw" }
        val parts = p.split('/')
        require(parts.none { it.isEmpty() || it == "." || it == ".." }) { "Unsafe path: $raw" }
        return p
    }
}
