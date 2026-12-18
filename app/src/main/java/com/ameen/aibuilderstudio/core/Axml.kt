package com.ameen.aibuilderstudio.core

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Read-only decoder for Android binary XML (compiled AndroidManifest.xml). */
object Axml {
    fun decode(bytes: ByteArray): String {
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        require(bytes.size >= 8 && b.getShort(0).toInt() == 0x0003) { "Not an Android binary XML file" }
        var strings = listOf<String>()
        val prefixes = HashMap<String, String>()
        val pending = mutableListOf<Pair<String, String>>()
        val out = StringBuilder()
        var depth = 0
        var p = b.getShort(2).toInt()
        fun str(i: Int) = strings.getOrElse(i) { "" }
        while (p + 8 <= bytes.size) {
            val type = b.getShort(p).toInt() and 0xffff
            val head = b.getShort(p + 2).toInt() and 0xffff
            val size = b.getInt(p + 4)
            require(size >= 8 && p + size <= bytes.size) { "Corrupt chunk at $p" }
            val ext = p + head
            when (type) {
                0x0001 -> strings = pool(b, p)
                0x0100 -> {
                    val prefix = str(b.getInt(ext)); val uri = str(b.getInt(ext + 4))
                    prefixes[uri] = prefix; pending += prefix to uri
                }
                0x0102 -> {
                    out.append("  ".repeat(depth)).append('<').append(str(b.getInt(ext + 4)))
                    pending.forEach { (k, v) -> out.append(" xmlns:$k=\"$v\"") }
                    pending.clear()
                    val start = b.getShort(ext + 8).toInt()
                    val each = b.getShort(ext + 10).toInt()
                    repeat(b.getShort(ext + 12).toInt() and 0xffff) { n ->
                        val a = ext + start + n * each
                        val ns = b.getInt(a)
                        val prefix = if (ns >= 0) prefixes[str(ns)]?.let { "$it:" } ?: "" else ""
                        val raw = b.getInt(a + 8)
                        val dt = b.get(a + 15).toInt() and 0xff
                        val d = b.getInt(a + 16)
                        val value = when {
                            raw >= 0 -> str(raw)
                            dt == 0x03 -> str(d)
                            dt == 0x12 -> (d != 0).toString()
                            dt == 0x10 -> d.toString()
                            dt == 0x01 -> "@0x%08x".format(d)
                            else -> "0x%08x".format(d)
                        }
                        out.append(' ').append(prefix).append(str(b.getInt(a + 4)))
                            .append("=\"").append(Office.esc(value)).append('"')
                    }
                    out.append(">\n"); depth++
                }
                0x0103 -> {
                    depth--
                    out.append("  ".repeat(depth.coerceAtLeast(0))).append("</").append(str(b.getInt(ext + 4))).append(">\n")
                }
            }
            p += size
        }
        return out.toString()
    }

    private fun pool(b: ByteBuffer, p: Int): List<String> {
        val count = b.getInt(p + 8)
        val utf8 = b.getInt(p + 16) and 0x100 != 0
        val data = p + b.getInt(p + 20)
        val offsets = p + (b.getShort(p + 2).toInt() and 0xffff)
        return List(count) { i ->
            var q = data + b.getInt(offsets + i * 4)
            if (utf8) {
                fun len(): Int {
                    val x = b.get(q++).toInt() and 0xff
                    return if (x and 0x80 != 0) ((x and 0x7f) shl 8) or (b.get(q++).toInt() and 0xff) else x
                }
                len()
                val n = len()
                String(ByteArray(n) { b.get(q + it) }, Charsets.UTF_8)
            } else {
                var n = b.getShort(q).toInt() and 0xffff; q += 2
                if (n and 0x8000 != 0) { n = ((n and 0x7fff) shl 16) or (b.getShort(q).toInt() and 0xffff); q += 2 }
                String(ByteArray(n * 2) { b.get(q + it) }, Charsets.UTF_16LE)
            }
        }
    }
}
