package com.ameen.aibuilderstudio.engine

import com.ameen.aibuilderstudio.core.Axml
import java.io.File
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object ModEngine {
    fun manifestText(file: File): String {
        val bytes = file.readBytes()
        return runCatching { Axml.decode(bytes) }.getOrElse { bytes.toString(Charsets.UTF_8) }
    }

    /** Repackages a folder. For APKs, old signatures are dropped and resources.arsc is stored uncompressed. */
    fun pack(dir: File, out: OutputStream, apk: Boolean) {
        val signature = Regex("""META-INF/([^/]+\.(SF|RSA|DSA|EC)|MANIFEST\.MF)""")
        ZipOutputStream(out.buffered()).use { z ->
            dir.walkTopDown().filter { it.isFile }.sortedBy { it.path }.forEach { f ->
                val name = f.relativeTo(dir).invariantSeparatorsPath
                if (apk && signature.matches(name)) return@forEach
                val entry = ZipEntry(name)
                if (apk && name == "resources.arsc") {
                    entry.method = ZipEntry.STORED
                    entry.size = f.length(); entry.compressedSize = f.length()
                    entry.crc = CRC32().apply { update(f.readBytes()) }.value
                }
                z.putNextEntry(entry)
                f.inputStream().use { it.copyTo(z) }
                z.closeEntry()
            }
        }
    }
}
