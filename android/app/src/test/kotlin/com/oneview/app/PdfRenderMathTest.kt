package com.oneview.app

import com.oneview.app.core.model.DocumentError
import com.oneview.app.engines.pdf.PdfRenderMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.FileNotFoundException
import java.io.IOException

class PdfRenderMathTest {

    @Test
    fun pdfHeaderValidationMatchesStandardMagicBytes() {
        assertTrue(PdfRenderMath.isPdfHeader("%PDF-1.4".toByteArray()))
        assertTrue(PdfRenderMath.isPdfHeader("%PDF-1.7".toByteArray()))
        assertTrue(PdfRenderMath.isPdfHeader("%PDF-2.0".toByteArray()))
        assertFalse(PdfRenderMath.isPdfHeader("%PDF".toByteArray()))
        assertFalse(PdfRenderMath.isPdfHeader("PK\u0003\u0004abc".toByteArray()))
        assertFalse(PdfRenderMath.isPdfHeader(ByteArray(0)))
    }

    @Test
    fun pageIndexClampHandlesEmptyAndOutOfBounds() {
        assertEquals(0, PdfRenderMath.clampPageIndex(0, 0))
        assertEquals(0, PdfRenderMath.clampPageIndex(-5, 10))
        assertEquals(0, PdfRenderMath.clampPageIndex(0, 10))
        assertEquals(4, PdfRenderMath.clampPageIndex(4, 10))
        assertEquals(9, PdfRenderMath.clampPageIndex(99, 10))
    }

    @Test
    fun standardPortraitPagePreservesAspectRatio() {
        // US Letter (612 x 792 pt)
        val dims = PdfRenderMath.calculateRenderDimensions(612, 792, targetWidthPx = 1440)
        assertEquals(1440, dims.widthPx)
        assertTrue("Expected ~1863px height, got ${dims.heightPx}", dims.heightPx in 1855..1870)
    }

    @Test
    fun landscapePageDoesNotStretchOrExceedCap() {
        val dims = PdfRenderMath.calculateRenderDimensions(792, 612, targetWidthPx = 1440)
        assertEquals(1440, dims.widthPx)
        assertTrue(dims.heightPx in 1105..1120)
        assertTrue(dims.widthPx > dims.heightPx)
    }

    @Test
    fun extremelyTallPageCapsHeightWithinGpuLimit() {
        val dims = PdfRenderMath.calculateRenderDimensions(200, 1600, targetWidthPx = 1440)
        assertTrue(dims.heightPx <= PdfRenderMath.MAX_DIMENSION_PX)
        assertTrue(dims.widthPx >= 1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun zeroDimensionPageIsRejectedCleanly() {
        PdfRenderMath.calculateRenderDimensions(0, 792)
    }

    @Test(expected = IllegalArgumentException::class)
    fun negativeDimensionPageIsRejectedCleanly() {
        PdfRenderMath.calculateRenderDimensions(612, -10)
    }

    @Test
    fun targetWidthIsClampedToSafeRange() {
        val tiny = PdfRenderMath.calculateRenderDimensions(612, 792, targetWidthPx = 10)
        assertEquals(PdfRenderMath.MIN_TARGET_WIDTH_PX, tiny.widthPx)

        val huge = PdfRenderMath.calculateRenderDimensions(612, 792, targetWidthPx = 9999)
        assertEquals(PdfRenderMath.MAX_TARGET_WIDTH_PX, huge.widthPx)
    }

    @Test
    fun oomFallbackResolutionStepsDownMonotonically() {
        assertEquals(960, PdfRenderMath.nextFallbackWidth(1440))
        assertEquals(640, PdfRenderMath.nextFallbackWidth(960))
        assertEquals(480, PdfRenderMath.nextFallbackWidth(640))
        assertNull(PdfRenderMath.nextFallbackWidth(480))
    }

    @Test
    fun seekableFallbackDetectsNonSeekableAndIoErrors() {
        assertTrue(PdfRenderMath.isSeekableFallbackCandidate(IllegalArgumentException("file descriptor not seekable")))
        assertTrue(PdfRenderMath.isSeekableFallbackCandidate(IOException("ESPIPE")))
        assertTrue(PdfRenderMath.isSeekableFallbackCandidate(IllegalStateException("Cannot seek pipe")))
        assertFalse(PdfRenderMath.isSeekableFallbackCandidate(SecurityException("password required")))
    }

    @Test
    fun securityExceptionMapsPasswordErrorsByApiLevel() {
        val pre35 = PdfRenderMath.classifyOpenError(SecurityException("pw"), sdkInt = 34, hasPassword = false)
        assertTrue(pre35 is DocumentError.PasswordRequired)
        assertTrue(pre35.userMessage.contains("Android 15", ignoreCase = true))

        val api35Missing = PdfRenderMath.classifyOpenError(SecurityException("pw"), sdkInt = 35, hasPassword = false)
        assertTrue(api35Missing is DocumentError.PasswordRequired)

        val api35Wrong = PdfRenderMath.classifyOpenError(SecurityException("pw"), sdkInt = 35, hasPassword = true)
        assertTrue(api35Wrong is DocumentError.IncorrectPassword)
    }

    @Test
    fun fileNotFoundOomAndCacheLimitMapToHonestErrors() {
        assertTrue(
            PdfRenderMath.classifyOpenError(FileNotFoundException("gone"), sdkInt = 34, hasPassword = false)
                is DocumentError.FileNotFound
        )
        assertTrue(
            PdfRenderMath.classifyOpenError(OutOfMemoryError("oom"), sdkInt = 34, hasPassword = false)
                is DocumentError.FileTooLarge
        )
        assertTrue(
            PdfRenderMath.classifyOpenError(
                IllegalStateException("File exceeds safe temporary cache limit"),
                sdkInt = 34,
                hasPassword = false
            ) is DocumentError.FileTooLarge
        )
        assertTrue(
            PdfRenderMath.classifyOpenError(IllegalStateException("bad xref"), sdkInt = 34, hasPassword = false)
                is DocumentError.CorruptedDocument
        )
    }
}
