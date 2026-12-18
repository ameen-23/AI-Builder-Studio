package com.ameen.aibuilderstudio.core

import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/** Dependency-free DOCX, XLSX and PPTX writers, plus text extraction. */
object Office {
    fun esc(s: String): String = buildString {
        for (c in s) when {
            c == '&' -> append("&amp;")
            c == '<' -> append("&lt;")
            c == '>' -> append("&gt;")
            c == '"' -> append("&quot;")
            c < ' ' && c != '\t' && c != '\n' -> {}
            else -> append(c)
        }
    }

    private const val HEAD = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>"""
    private const val REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val PKG = "http://schemas.openxmlformats.org/package/2006"
    private const val CT = "application/vnd.openxmlformats-officedocument"

    private fun rels(vararg items: Pair<String, String>) = HEAD +
        """<Relationships xmlns="$PKG/relationships">""" +
        items.mapIndexed { i, (type, target) ->
            """<Relationship Id="rId${i + 1}" Type="$REL/$type" Target="$target"/>"""
        }.joinToString("") + "</Relationships>"

    private fun types(vararg parts: Pair<String, String>) = HEAD +
        """<Types xmlns="$PKG/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/>""" +
        parts.joinToString("") { (p, t) -> """<Override PartName="$p" ContentType="$CT.$t"/>""" } + "</Types>"

    private fun pack(files: Map<String, String>) =
        Zips.zipMap(files.mapValues { it.value.toByteArray() })

    fun docx(text: String): ByteArray {
        val body = text.split("\n").joinToString("") { line ->
            val heading = line.startsWith("# ")
            val t = esc(if (heading) line.drop(2) else line)
            val rp = if (heading) """<w:rPr><w:b/><w:sz w:val="32"/></w:rPr>""" else ""
            """<w:p><w:r>$rp<w:t xml:space="preserve">$t</w:t></w:r></w:p>"""
        }
        return pack(linkedMapOf(
            "[Content_Types].xml" to types("/word/document.xml" to "wordprocessingml.document.main+xml"),
            "_rels/.rels" to rels("officeDocument" to "word/document.xml"),
            "word/document.xml" to """$HEAD<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>$body<w:sectPr/></w:body></w:document>"""
        ))
    }

    fun columnName(index: Int): String {
        var n = index + 1
        val s = StringBuilder()
        while (n > 0) { n--; s.append('A' + n % 26); n /= 26 }
        return s.reverse().toString()
    }

    fun xlsx(rows: List<List<String>>): ByteArray {
        val number = Regex("""-?(0|[1-9]\d{0,14})(\.\d+)?""")
        val data = rows.mapIndexed { r, row ->
            """<row r="${r + 1}">""" + row.mapIndexed { c, v ->
                val ref = columnName(c) + (r + 1)
                if (number.matches(v)) """<c r="$ref"><v>$v</v></c>"""
                else """<c r="$ref" t="inlineStr"><is><t xml:space="preserve">${esc(v)}</t></is></c>"""
            }.joinToString("") + "</row>"
        }.joinToString("")
        val ns = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
        return pack(linkedMapOf(
            "[Content_Types].xml" to types(
                "/xl/workbook.xml" to "spreadsheetml.sheet.main+xml",
                "/xl/worksheets/sheet1.xml" to "spreadsheetml.worksheet+xml"),
            "_rels/.rels" to rels("officeDocument" to "xl/workbook.xml"),
            "xl/_rels/workbook.xml.rels" to rels("worksheet" to "worksheets/sheet1.xml"),
            "xl/workbook.xml" to """$HEAD<workbook xmlns="$ns" xmlns:r="$REL"><sheets><sheet name="Sheet1" sheetId="1" r:id="rId1"/></sheets></workbook>""",
            "xl/worksheets/sheet1.xml" to """$HEAD<worksheet xmlns="$ns"><sheetData>$data</sheetData></worksheet>"""
        ))
    }

    /** Slides are separated by a line containing only ---. First line of each is the title. */
    fun pptx(text: String): ByteArray {
        val slides = text.split(Regex("""(?m)^---\s*$""")).map { it.trim() }.filter { it.isNotEmpty() }
            .ifEmpty { listOf(" ") }
        val ns = """xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="$REL" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main""""
        val tree = """<p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/>"""
        fun box(id: Int, y: Int, h: Int, size: Int, lines: List<String>) =
            """<p:sp><p:nvSpPr><p:cNvPr id="$id" name="Text $id"/><p:cNvSpPr txBox="1"/><p:nvPr/></p:nvSpPr><p:spPr><a:xfrm><a:off x="685800" y="$y"/><a:ext cx="7772400" cy="$h"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></p:spPr><p:txBody><a:bodyPr wrap="square"><a:normAutofit/></a:bodyPr><a:lstStyle/>""" +
            lines.joinToString("") { """<a:p><a:r><a:rPr lang="en-US" sz="$size"/><a:t>${esc(it)}</a:t></a:r></a:p>""" } +
            "</p:txBody></p:sp>"
        val solid = { c: String -> """<a:solidFill><a:srgbClr val="$c"/></a:solidFill>""" }
        val colors = listOf("dk1" to "000000", "lt1" to "FFFFFF", "dk2" to "1F1F1F", "lt2" to "EEEEEE",
            "accent1" to "22C55E", "accent2" to "8B5CF6", "accent3" to "0EA5E9", "accent4" to "F59E0B",
            "accent5" to "EF4444", "accent6" to "64748B", "hlink" to "2563EB", "folHlink" to "7C3AED")
            .joinToString("") { (k, v) -> """<a:$k><a:srgbClr val="$v"/></a:$k>""" }
        val font = """<a:latin typeface="Calibri"/><a:ea typeface=""/><a:cs typeface=""/>"""
        val fill3 = solid("22C55E").repeat(3)
        val theme = """$HEAD<a:theme xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" name="Studio"><a:themeElements><a:clrScheme name="Studio">$colors</a:clrScheme><a:fontScheme name="Studio"><a:majorFont>$font</a:majorFont><a:minorFont>$font</a:minorFont></a:fontScheme><a:fmtScheme name="Studio"><a:fillStyleLst>$fill3</a:fillStyleLst><a:lnStyleLst>${"""<a:ln>${solid("000000")}</a:ln>""".repeat(3)}</a:lnStyleLst><a:effectStyleLst>${"<a:effectStyle><a:effectLst/></a:effectStyle>".repeat(3)}</a:effectStyleLst><a:bgFillStyleLst>$fill3</a:bgFillStyleLst></a:fmtScheme></a:themeElements></a:theme>"""
        val files = linkedMapOf<String, String>()
        val parts = mutableListOf(
            "/ppt/presentation.xml" to "presentationml.presentation.main+xml",
            "/ppt/slideMasters/slideMaster1.xml" to "presentationml.slideMaster+xml",
            "/ppt/slideLayouts/slideLayout1.xml" to "presentationml.slideLayout+xml",
            "/ppt/theme/theme1.xml" to "theme+xml")
        slides.indices.forEach { parts += "/ppt/slides/slide${it + 1}.xml" to "presentationml.slide+xml" }
        files["[Content_Types].xml"] = types(*parts.toTypedArray())
        files["_rels/.rels"] = rels("officeDocument" to "ppt/presentation.xml")
        files["ppt/_rels/presentation.xml.rels"] = rels(
            "slideMaster" to "slideMasters/slideMaster1.xml",
            *slides.indices.map { "slide" to "slides/slide${it + 1}.xml" }.toTypedArray())
        files["ppt/presentation.xml"] = """$HEAD<p:presentation $ns><p:sldMasterIdLst><p:sldMasterId id="2147483648" r:id="rId1"/></p:sldMasterIdLst><p:sldIdLst>""" +
            slides.indices.joinToString("") { """<p:sldId id="${256 + it}" r:id="rId${it + 2}"/>""" } +
            """</p:sldIdLst><p:sldSz cx="9144000" cy="6858000"/><p:notesSz cx="6858000" cy="9144000"/></p:presentation>"""
        files["ppt/theme/theme1.xml"] = theme
        files["ppt/slideMasters/slideMaster1.xml"] = """$HEAD<p:sldMaster $ns><p:cSld><p:spTree>$tree</p:spTree></p:cSld><p:clrMap bg1="lt1" tx1="dk1" bg2="lt2" tx2="dk2" accent1="accent1" accent2="accent2" accent3="accent3" accent4="accent4" accent5="accent5" accent6="accent6" hlink="hlink" folHlink="folHlink"/><p:sldLayoutIdLst><p:sldLayoutId id="2147483649" r:id="rId1"/></p:sldLayoutIdLst></p:sldMaster>"""
        files["ppt/slideMasters/_rels/slideMaster1.xml.rels"] = rels("slideLayout" to "../slideLayouts/slideLayout1.xml", "theme" to "../theme/theme1.xml")
        files["ppt/slideLayouts/slideLayout1.xml"] = """$HEAD<p:sldLayout $ns type="blank"><p:cSld><p:spTree>$tree</p:spTree></p:cSld></p:sldLayout>"""
        files["ppt/slideLayouts/_rels/slideLayout1.xml.rels"] = rels("slideMaster" to "../slideMasters/slideMaster1.xml")
        slides.forEachIndexed { i, s ->
            val lines = s.lines()
            val rest = lines.drop(1)
            files["ppt/slides/slide${i + 1}.xml"] = """$HEAD<p:sld $ns><p:cSld><p:spTree>$tree""" +
                box(2, 457200, 1143000, 3600, listOf(lines.first())) +
                (if (rest.isEmpty()) "" else box(3, 1828800, 4572000, 2000, rest)) +
                "</p:spTree></p:cSld></p:sld>"
            files["ppt/slides/_rels/slide${i + 1}.xml.rels"] = rels("slideLayout" to "../slideLayouts/slideLayout1.xml")
        }
        return pack(files)
    }

    /** Plain-text extraction from DOCX, XLSX (inline and shared strings, values) or PPTX. */
    fun extractText(bytes: ByteArray): String {
        val wanted = Regex("""word/document\.xml|xl/sharedStrings\.xml|xl/worksheets/sheet\d+\.xml|ppt/slides/slide\d+\.xml""")
        val found = sortedMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (wanted.matches(e.name)) found[e.name] = z.readBytes().toString(Charsets.UTF_8)
            }
        }
        require(found.isNotEmpty()) { "Not a DOCX, XLSX or PPTX file" }
        return found.values.joinToString("\n") { xml ->
            xml.replace(Regex("</w:p>|</a:p>|</row>|</si>"), "\n")
                .replace(Regex("</c>"), "\t")
                .replace(Regex("<[^>]+>"), "")
                .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&apos;", "'").replace("&amp;", "&").trim()
        }.trim()
    }
}

object Csv {
    fun parse(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (quoted) {
                if (c == '"' && text.getOrNull(i + 1) == '"') { cell.append('"'); i++ }
                else if (c == '"') quoted = false
                else cell.append(c)
            } else when (c) {
                '"' -> quoted = true
                ',' -> { row.add(cell.toString()); cell.clear() }
                '\r' -> {}
                '\n' -> { row.add(cell.toString()); cell.clear(); rows.add(row); row = mutableListOf() }
                else -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) { row.add(cell.toString()); rows.add(row) }
        return rows
    }
}
