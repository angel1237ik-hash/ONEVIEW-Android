package com.oneview.app.engines.pdf

import com.oneview.app.core.model.DocumentError

data class PdfRenderDimensions(
    val widthPx: Int,
    val heightPx: Int
)

/**
 * Pure JVM-testable PDF sizing, validation, fallback, and error-classification helpers
 * shared by PdfDocumentEngine and unit tests.
 */
object PdfRenderMath {

    const val DEFAULT_TARGET_WIDTH_PX = 1440
    const val MIN_TARGET_WIDTH_PX = 320
    const val MAX_TARGET_WIDTH_PX = 1800
    const val MAX_DIMENSION_PX = 2560

    fun isPdfHeader(bytes: ByteArray): Boolean {
        if (bytes.size < 5) return false
        return bytes[0] == '%'.code.toByte() &&
            bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'D'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[4] == '-'.code.toByte()
    }

    fun clampPageIndex(pageIndex: Int, pageCount: Int): Int {
        if (pageCount <= 0) return 0
        return pageIndex.coerceIn(0, pageCount - 1)
    }

    /**
     * Computes safe bitmap dimensions preserving the page aspect ratio while keeping
     * both sides within Android Canvas/GPU texture limits and preventing 0px/extreme allocations.
     */
    fun calculateRenderDimensions(
        pageWidthPt: Int,
        pageHeightPt: Int,
        targetWidthPx: Int = DEFAULT_TARGET_WIDTH_PX,
        maxDimensionPx: Int = MAX_DIMENSION_PX
    ): PdfRenderDimensions {
        require(pageWidthPt > 0 && pageHeightPt > 0) {
            "Invalid PDF page dimensions: ${pageWidthPt}x${pageHeightPt}"
        }
        val clampedTarget = targetWidthPx.coerceIn(MIN_TARGET_WIDTH_PX, MAX_TARGET_WIDTH_PX)
        val aspect = (pageHeightPt.toFloat() / pageWidthPt.toFloat()).coerceIn(0.1f, 10f)
        var width = clampedTarget.coerceAtMost(maxDimensionPx)
        var height = (width * aspect).toInt().coerceAtLeast(1)
        if (height > maxDimensionPx) {
            height = maxDimensionPx
            width = (height / aspect).toInt().coerceAtLeast(1)
        }
        if (width > maxDimensionPx) {
            width = maxDimensionPx
            height = (width * aspect).toInt().coerceAtLeast(1)
        }
        return PdfRenderDimensions(
            widthPx = width.coerceAtLeast(1),
            heightPx = height.coerceAtLeast(1)
        )
    }

    /**
     * Progressive lower-resolution widths used to recover gracefully from OOM
     * on memory-constrained devices.
     */
    fun nextFallbackWidth(currentWidthPx: Int): Int? = when {
        currentWidthPx > 1080 -> 960
        currentWidthPx > 720 -> 640
        currentWidthPx > 480 -> 480
        else -> null
    }

    fun isSeekableFallbackCandidate(error: Throwable): Boolean {
        val msg = error.message.orEmpty().lowercase()
        return error is IllegalArgumentException ||
            error is java.io.IOException ||
            msg.contains("seek") ||
            msg.contains("pipe") ||
            msg.contains("espipe") ||
            msg.contains("not a file") ||
            msg.contains("format")
    }

    fun classifyOpenError(
        error: Throwable,
        sdkInt: Int,
        hasPassword: Boolean
    ): DocumentError = when (error) {
        is SecurityException -> {
            when {
                sdkInt < 35 -> DocumentError.PasswordRequired(
                    userMessage = "Opening password-protected PDFs natively requires Android 15 (API 35) or newer. Open this PDF with another installed PDF reader.",
                    diagnostic = error.message
                )
                !hasPassword -> DocumentError.PasswordRequired(diagnostic = error.message)
                else -> DocumentError.IncorrectPassword(diagnostic = error.message)
            }
        }
        is java.io.FileNotFoundException -> DocumentError.FileNotFound(diagnostic = error.message)
        is OutOfMemoryError -> DocumentError.FileTooLarge(
            userMessage = "This PDF requires more memory than currently available.",
            diagnostic = error.message
        )
        is IllegalStateException -> {
            if (error.message?.contains("temporary cache limit", ignoreCase = true) == true) {
                DocumentError.FileTooLarge(
                    userMessage = "This PDF exceeds the 100 MB temporary cache limit for unseekable streams. Open it directly from local storage or with another PDF reader.",
                    diagnostic = error.message
                )
            } else {
                DocumentError.CorruptedDocument(diagnostic = error.message)
            }
        }
        else -> DocumentError.CorruptedDocument(diagnostic = error.message)
    }
}
