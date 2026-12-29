package com.oneview.app

import com.oneview.app.engines.text.TextStreamDecoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class TextStreamDecoderTest {

    @Test
    fun stripsUtf8BomAndDecodesCleanly() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
            "Hello ONEVIEW".toByteArray(Charsets.UTF_8)
        val decoded = TextStreamDecoder.decode(ByteArrayInputStream(bytes))
        assertEquals("Hello ONEVIEW", decoded.text)
        assertFalse(decoded.isTruncated)
    }

    @Test
    fun detectsUtf16LeBom() {
        val bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) +
            "ONEVIEW UTF16".toByteArray(Charsets.UTF_16LE)
        val decoded = TextStreamDecoder.decode(ByteArrayInputStream(bytes))
        assertEquals("ONEVIEW UTF16", decoded.text)
        assertFalse(decoded.isTruncated)
    }

    @Test
    fun setsTruncatedFlagWhenExactBoundaryIsExceededWithinBuffer() {
        val payload = "A".repeat(120).toByteArray(Charsets.UTF_8)
        val decoded = TextStreamDecoder.decode(ByteArrayInputStream(payload), maxChars = 50)
        assertEquals(50, decoded.text.length)
        assertTrue(decoded.isTruncated)
    }
}
