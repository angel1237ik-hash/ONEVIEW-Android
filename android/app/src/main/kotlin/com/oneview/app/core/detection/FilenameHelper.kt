package com.oneview.app.core.detection

import java.net.URLDecoder

/**
 * Pure JVM-testable filename and extension normalization helpers for messy
 * filenames delivered by external Android content providers (WhatsApp, Gmail, Drive, etc.).
 */
object FilenameHelper {

    fun sanitizeDisplayName(rawName: String?, fallbackUriSegment: String?): String {
        val candidate = rawName?.trim()?.takeIf { it.isNotEmpty() }
            ?: fallbackUriSegment?.substringAfterLast('/')?.trim()?.takeIf { it.isNotEmpty() }
            ?: "Document"
        val decoded = runCatching {
            // URLDecoder is for form data and would turn a literal '+' into a space.
            if (candidate.contains('%')) URLDecoder.decode(candidate.replace("+", "%2B"), Charsets.UTF_8.name()) else candidate
        }.getOrDefault(candidate)
        val stripped = decoded
            .replace('\\', '/')
            .substringAfterLast('/')
            .replace(Regex("[\\u0000-\\u001F\\u007F]"), "")
            .trim()
        return stripped.ifEmpty { "Document" }
    }

    /**
     * Extracts a normalized lowercase file extension without leading dot.
     * Returns empty string for extension-less names and dotfiles like ".gitignore".
     */
    fun extractExtension(displayName: String): String {
        val name = displayName.trim()
        val lastDot = name.lastIndexOf('.')
        if (lastDot <= 0 || lastDot == name.length - 1) return ""
        val ext = name.substring(lastDot + 1).lowercase().trim()
        return if (ext.length in 1..12 && ext.all { it.isLetterOrDigit() }) ext else ""
    }

    fun isTarGzName(displayName: String): Boolean {
        val lower = displayName.trim().lowercase()
        return lower.endsWith(".tar.gz") || lower.endsWith(".tgz")
    }
}
