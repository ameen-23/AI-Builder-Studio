package com.ameen.aibuilderstudio.core

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files

class CoreTest {
    private fun tmp(): File = Files.createTempDirectory("abs").toFile()

    @Test fun parsesMultipleFiles() {
        val f = FileProtocol.parse("hi\n<<<FILE a/b.txt>>>\none\n<<<END>>>\n<<<FILE c.kt>>>\ntwo\n<<<END>>>")
        assertEquals(listOf(GenFile("a/b.txt", "one\n"), GenFile("c.kt", "two\n")), f)
    }
    @Test(expected = IllegalArgumentException::class) fun rejectsTruncatedOutput() {
        FileProtocol.parse("<<<FILE a.txt>>>\nhalf")
    }
    @Test fun rejectsUnsafePaths() {
        listOf("../x", "/etc/x", "a/../../b", "C:\\x", "a//b", "").forEach {
            assertThrows(it, IllegalArgumentException::class.java) { FileProtocol.safePath(it) }
        }
    }
    @Test fun zipRoundTrip() {
        val d = tmp()
        val n = Zips.unzip(ByteArrayInputStream(Zips.zipMap(mapOf("x/y.txt" to "ok".toByteArray()))), d)
        assertEquals(1, n); assertEquals("ok", File(d, "x/y.txt").readText())
    }
    @Test(expected = IllegalArgumentException::class) fun zipSlipBlocked() {
        Zips.unzip(ByteArrayInputStream(Zips.zipMap(mapOf("../evil" to byteArrayOf(1)))), tmp())
    }
    @Test(expected = IllegalArgumentException::class) fun zipBombBlocked() {
        Zips.unzip(ByteArrayInputStream(Zips.zipMap(mapOf("big" to ByteArray(5000)))), tmp(), maxBytes = 1000)
    }
    @Test fun csv() {
        assertEquals(listOf(listOf("a", "b,c"), listOf("d\"e", "f\ng")), Csv.parse("a,\"b,c\"\r\n\"d\"\"e\",\"f\ng\""))
    }
    @Test fun docxRoundTrip() {
        assertEquals("Title\nTom & <Jerry>", Office.extractText(Office.docx("# Title\nTom & <Jerry>")))
    }
    @Test fun xlsxRoundTrip() {
        val t = Office.extractText(Office.xlsx(listOf(listOf("Name", "Age"), listOf("Ali", "30"))))
        assertTrue(t.contains("Ali") && t.contains("30"))
    }
    @Test fun pptxRoundTrip() {
        val t = Office.extractText(Office.pptx("First\nbody\n---\nSecond"))
        assertTrue(t.contains("First") && t.contains("body") && t.contains("Second"))
    }
    @Test fun columns() {
        assertEquals(listOf("A", "Z", "AA", "AZ", "BA"), listOf(0, 25, 26, 51, 52).map(Office::columnName))
    }
    @Test fun workerName() {
        assertEquals("my-cool-site", WorkerBundle.workerName("  My Cool Site!! "))
        assertEquals("ai-builder-site", WorkerBundle.workerName("!!!"))
    }
    @Test fun bundleStaticAndBackend() {
        val d = tmp()
        File(d, "public").mkdirs(); File(d, "public/index.html").writeText("<h1>x</h1>")
        assertEquals(setOf("main.js"), WorkerBundle.build(d).keys)
        File(d, "worker").mkdirs(); File(d, "worker/index.js").writeText("export default {}")
        val b = WorkerBundle.build(d)
        assertEquals(setOf("main.js", "index.js"), b.keys)
        assertTrue(b.getValue("main.js").contains("/index.html"))
    }
    @Test(expected = IllegalArgumentException::class) fun bundleNeedsContent() { WorkerBundle.build(tmp()) }

    @Test fun decodesBinaryManifest() {
        val strs = listOf("manifest", "package", "com.example.demo")
        val data = ByteBuffer.allocate(256).order(ByteOrder.LITTLE_ENDIAN)
        val offs = strs.map { s ->
            val o = data.position()
            data.putShort(s.length.toShort()); s.forEach { data.putChar(it) }; data.putShort(0); o
        }
        while (data.position() % 4 != 0) data.put(0)
        val dataLen = data.position()
        val poolSize = 28 + 12 + dataLen
        val total = 8 + poolSize + 56 + 24
        val b = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        b.putShort(3).putShort(8).putInt(total)
        b.putShort(1).putShort(28).putInt(poolSize).putInt(3).putInt(0).putInt(0).putInt(40).putInt(0)
        offs.forEach { b.putInt(it) }
        b.put(data.array(), 0, dataLen)
        b.putShort(0x102).putShort(16).putInt(56).putInt(1).putInt(-1)
        b.putInt(-1).putInt(0).putShort(20).putShort(20).putShort(1).putShort(0).putShort(0).putShort(0)
        b.putInt(-1).putInt(1).putInt(2).putShort(8).put(0).put(3).putInt(2)
        b.putShort(0x103).putShort(16).putInt(24).putInt(1).putInt(-1).putInt(-1).putInt(0)
        assertEquals("<manifest package=\"com.example.demo\">\n</manifest>\n", Axml.decode(b.array()))
    }
    @Test(expected = IllegalArgumentException::class) fun rejectsNonAxml() { Axml.decode("plain text".toByteArray()) }
}
