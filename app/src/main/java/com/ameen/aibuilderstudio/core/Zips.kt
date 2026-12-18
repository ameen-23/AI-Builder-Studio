package com.ameen.aibuilderstudio.core

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object Zips {
    const val MAX_ENTRIES = 30_000
    const val MAX_BYTES = 512L * 1024 * 1024

    fun zipDir(dir: File, out: OutputStream) {
        ZipOutputStream(out.buffered()).use { z ->
            dir.walkTopDown().filter { it.isFile }.sortedBy { it.path }.forEach { f ->
                z.putNextEntry(ZipEntry(f.relativeTo(dir).invariantSeparatorsPath))
                f.inputStream().use { it.copyTo(z) }
                z.closeEntry()
            }
        }
    }

    fun zipMap(files: Map<String, ByteArray>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            files.forEach { (name, data) -> z.putNextEntry(ZipEntry(name)); z.write(data); z.closeEntry() }
        }
        return bos.toByteArray()
    }

    /** Extracts safely: rejects path traversal and zip bombs. Returns the file count. */
    fun unzip(input: InputStream, dest: File, maxBytes: Long = MAX_BYTES): Int {
        dest.mkdirs()
        val root = dest.canonicalFile
        var total = 0L
        var count = 0
        val buf = ByteArray(16 * 1024)
        ZipInputStream(input.buffered()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                val target = File(root, e.name).canonicalFile
                require(target.path.startsWith(root.path + File.separator)) { "Unsafe ZIP entry: ${e.name}" }
                if (e.isDirectory) { target.mkdirs(); continue }
                require(++count <= MAX_ENTRIES) { "Archive has too many files" }
                target.parentFile?.mkdirs()
                target.outputStream().use { o ->
                    while (true) {
                        val n = z.read(buf)
                        if (n < 0) break
                        total += n
                        require(total <= maxBytes) { "Archive expands beyond the size limit" }
                        o.write(buf, 0, n)
                    }
                }
            }
        }
        return count
    }
}
