package com.oneview.app.core.model

import kotlinx.serialization.Serializable

enum class DocumentCategory(val label: String, val shortLabel: String) {
    PDF("PDF", "PDF"),
    WORD("Docs", "DOC"),
    SPREADSHEET("Sheets", "XLS"),
    PRESENTATION("Slides", "PPT"),
    EBOOK("Books", "EPUB"),
    IMAGE("Images", "IMG"),
    TEXT("Text", "TXT"),
    AUDIO("Music", "MP3"),
    VIDEO("Videos", "MP4"),
    ARCHIVE("Archives", "ZIP"),
    WEB("Web & Data", "WEB"),
    EMAIL("Email", "EML"),
    PUBLISHING("Publishing", "PUB"),
    OTHER("Other", "FILE")
}

enum class CapabilityLevel(val level: Int, val label: String) {
    LEVEL_0(0, "Recognized, unsupported"),
    LEVEL_1(1, "Basic viewing"),
    LEVEL_2(2, "Viewing, search and navigation"),
    LEVEL_3(3, "Selection, copy or annotation"),
    LEVEL_4(4, "Basic editing"),
    LEVEL_5(5, "High-fidelity editing")
}

enum class EngineId {
    PDF_RENDERER,
    TEXT_ENGINE,
    IMAGE_ENGINE,
    HTML_SVG_ENGINE,
    ARCHIVE_ENGINE,
    EBOOK_ENGINE,
    OFFICE_ENGINE,
    CONVERTED_ENGINE,
    MEDIA_ENGINE,
    EXTRA_ENGINE,
    UNSUPPORTED
}

enum class ThemeMode { SYSTEM, DARK, LIGHT }

enum class AccentChoice { BLUE, VIOLET }

enum class SortField { DATE, NAME, SIZE, TYPE }

data class FormatDefinition(
    val id: String,
    val label: String,
    val category: DocumentCategory,
    val extensions: Set<String>,
    val mimeTypes: Set<String>,
    val detectionStrategy: String,
    val engineId: EngineId,
    val capabilityLevel: CapabilityLevel,
    val offlineSupported: Boolean,
    val editingSupported: Boolean,
    val searchSupported: Boolean,
    val passwordSupported: Boolean,
    val knownLimitations: String,
    val testStatus: String
)

data class DocumentMetadata(
    val uriString: String,
    val displayName: String,
    val extension: String,
    val declaredMimeType: String?,
    val detectedMimeType: String,
    val signatureLabel: String,
    val sizeBytes: Long?,
    val lastModifiedMillis: Long?,
    val isReadOnly: Boolean,
    val format: FormatDefinition?,
    val category: DocumentCategory,
    val engineId: EngineId,
    val capabilityLevel: CapabilityLevel
)

sealed interface DocumentError {
    val userTitle: String
    val userMessage: String
    val diagnostic: String?

    data class UnsupportedFormat(
        override val userTitle: String = "Can't open this file",
        override val userMessage: String = "This format isn't supported yet.",
        override val diagnostic: String? = null
    ) : DocumentError

    data class CorruptedDocument(
        override val userTitle: String = "Couldn't open this document",
        override val userMessage: String = "The file appears corrupted or incomplete.",
        override val diagnostic: String? = null
    ) : DocumentError

    data class PasswordRequired(
        override val userTitle: String = "Password required",
        override val userMessage: String = "This document is encrypted and requires a password.",
        override val diagnostic: String? = null
    ) : DocumentError

    data class IncorrectPassword(
        override val userTitle: String = "Incorrect password",
        override val userMessage: String = "Please check the password and try again.",
        override val diagnostic: String? = null
    ) : DocumentError

    data class PermissionDenied(
        override val userTitle: String = "Access expired",
        override val userMessage: String = "Permission to read this document is no longer available. Open it again.",
        override val diagnostic: String? = null
    ) : DocumentError

    data class FileNotFound(
        override val userTitle: String = "File not found",
        override val userMessage: String = "This document may have been moved or deleted.",
        override val diagnostic: String? = null
    ) : DocumentError

    data class FileTooLarge(
        override val userTitle: String = "File is very large",
        override val userMessage: String = "This document exceeds the safe in-memory viewing limit.",
        override val diagnostic: String? = null
    ) : DocumentError

    data class EngineUnavailable(
        override val userTitle: String = "Engine unavailable",
        override val userMessage: String = "No verified offline engine is bundled for this format yet.",
        override val diagnostic: String? = null
    ) : DocumentError

    data class RenderingFailed(
        override val userTitle: String = "Rendering failed",
        override val userMessage: String = "ONEVIEW could not display this page safely.",
        override val diagnostic: String? = null
    ) : DocumentError

    data class EmptyDocument(
        override val userTitle: String = "Empty file",
        override val userMessage: String = "This file contains no data (0 bytes).",
        override val diagnostic: String? = null
    ) : DocumentError

    data object OperationCancelled : DocumentError {
        override val userTitle: String = "Cancelled"
        override val userMessage: String = "Opening was cancelled."
        override val diagnostic: String? = null
    }
}

sealed interface LoadResult<out T> {
    data object Loading : LoadResult<Nothing>
    data class Success<T>(val data: T) : LoadResult<T>
    data class Failure(
        val error: DocumentError,
        val metadata: DocumentMetadata? = null
    ) : LoadResult<Nothing>
}

@Serializable
data class ReadingPosition(
    val pageIndex: Int = 0,
    val totalPages: Int = 1,
    val scrollOffset: Int = 0,
    val zoom: Float = 1f
)
