package com.oneview.app

import com.oneview.app.engines.structured.StructuredParsers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StructuredParsersTest {

    @Test
    fun markdownRendersElementsAndBlocksJavascriptLinks() {
        val md = """
            # ONEVIEW Title
            A **bold** and *italic* note with `inline()` and [bad](javascript:alert(1)) and [ok](https://example.com).
            - [x] Done item
            - [ ] Pending item
            > Quoted line
            | Col A | Col B |
            | --- | --- |
            | 1 | 2 |
        """.trimIndent()
        val html = StructuredParsers.markdownToHtml(md)
        assertTrue(html.contains("<h1>ONEVIEW Title</h1>"))
        assertTrue(html.contains("<strong>bold</strong>"))
        assertTrue(html.contains("<em>italic</em>"))
        assertTrue(html.contains("<code>inline()</code>"))
        assertTrue(html.contains("""<a href="https://example.com">ok</a>"""))
        assertFalse(html.contains("javascript:"))
        assertTrue(html.contains("<table>"))
        assertTrue(html.contains("<blockquote>"))
    }

    @Test
    fun csvParsesQuotedFieldsEscapesAndDetectsDelimiter() {
        val csv = "Name,Note,Score\n\"Doe, Jane\",\"Said \"\"hi\"\"\",95\n\"Line\nBreak\",OK,88"
        val parsed = StructuredParsers.parseCsvTable(csv)
        assertEquals(3, parsed.rows.size)
        assertEquals("Doe, Jane", parsed.rows[1][0])
        assertEquals("Said \"hi\"", parsed.rows[1][1])
        assertEquals("Line\nBreak", parsed.rows[2][0])
        assertEquals("Comma (,)", parsed.delimiterLabel)
    }

    @Test
    fun csvEnforcesRowCapAndReportsTruncation() {
        val sb = StringBuilder("a,b\n")
        repeat(10) { sb.append("r$it,v$it\n") }
        val parsed = StructuredParsers.parseCsvTable(sb.toString(), maxRows = 4)
        assertEquals(4, parsed.rows.size)
        assertTrue(parsed.isTruncated)
    }

    @Test
    fun jsonPrettyPrintsValidAndWarnsOnInvalid() {
        val valid = StructuredParsers.formatJson("""{"app":"ONEVIEW","pages":3}""")
        assertNull(valid.warning)
        assertTrue(valid.content.contains("\n  \"app\": \"ONEVIEW\""))

        val invalid = StructuredParsers.formatJson("""{"broken": [1, 2}""")
        assertNotNull(invalid.warning)
        assertTrue(invalid.warning!!.contains("Invalid JSON"))
    }

    @Test
    fun xmlFormatsValidAndRejectsXxeGracefully() {
        val valid = StructuredParsers.formatXml("<root><item>One</item></root>")
        assertNull(valid.warning)
        assertTrue(valid.content.contains("<item>One</item>"))

        val xxe = """<!DOCTYPE a [<!ENTITY x SYSTEM "file:///etc/passwd">]><a>&x;</a>"""
        val res = StructuredParsers.formatXml(xxe)
        assertNotNull(res.warning)
    }

    @Test
    fun rtfConvertsFormattingEscapesAndSkipsFontTable() {
        val rtf = """{\rtf1\ansi{\fonttbl{\f0 Arial;}}{\colortbl;\red0\green0\blue0;}\b Hello\b0  \i World\i0\par caf\'e9 \u8364?}"""
        val html = StructuredParsers.rtfToHtml(rtf)
        assertFalse(html.contains("Arial"))
        assertTrue(html.contains("<strong>Hello</strong>"))
        assertTrue(html.contains("<em>World</em>"))
        assertTrue(html.contains("café"))
        assertTrue(html.contains("€"))
    }

    @Test
    fun htmlAndSvgSanitizersStripScriptsAndEventHandlers() {
        val dirtyHtml = """<div><script>alert(1)</script><iframe src="https://evil.test"></iframe><p onclick="x()">Safe</p><a href="javascript:bad()">Link</a></div>"""
        val cleanHtml = StructuredParsers.sanitizeHtmlForOfflineView(dirtyHtml)
        assertFalse(cleanHtml.contains("<script"))
        assertFalse(cleanHtml.contains("<iframe"))
        assertFalse(cleanHtml.contains("onclick"))
        assertFalse(cleanHtml.contains("javascript:"))
        assertTrue(cleanHtml.contains("Safe"))

        val dirtySvg = """<svg onload="evil()"><script>alert(1)</script><foreignObject><div>x</div></foreignObject><circle r="10"/></svg>"""
        val cleanSvg = StructuredParsers.sanitizeSvgForOfflineView(dirtySvg)
        assertFalse(cleanSvg.contains("<script"))
        assertFalse(cleanSvg.contains("foreignObject"))
        assertFalse(cleanSvg.contains("onload"))
        assertTrue(cleanSvg.contains("<circle"))
    }
}
