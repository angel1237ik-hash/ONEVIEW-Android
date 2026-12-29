package com.oneview.app.engines.office

import android.net.Uri
import com.oneview.app.core.document.DocumentEngine
import com.oneview.app.core.document.DocumentSession
import com.oneview.app.core.model.CapabilityLevel
import com.oneview.app.core.model.DocumentError
import com.oneview.app.core.model.DocumentMetadata
import com.oneview.app.core.model.EngineId
import com.oneview.app.core.model.LoadResult

/**
 * Explicit Level 0 integration boundary for Microsoft Office & OpenDocument formats.
 *
 * Intentionally does NOT render fake documents or silently strip formatting via text extraction.
 * Planned Phase 6 options documented in /documentation/FORMAT_SUPPORT.md and DEPENDENCIES.md:
 *   1. Collabora / LibreOfficeKit (MPL-2.0, full offline, very high NDK build complexity & APK size)
 *   2. ONLYOFFICE mobile WebView (AGPLv3 / Commercial license required)
 */
class OfficeEngineBoundary : DocumentEngine {
    override val engineId: EngineId = EngineId.OFFICE_BOUNDARY
    override val displayName: String = "Office Engine Boundary (Pending)"
    override val capabilityLevel: CapabilityLevel = CapabilityLevel.LEVEL_0
    override val supportedExtensions: Set<String> = emptySet()
    override val isEditable: Boolean = false

    override fun canHandle(metadata: DocumentMetadata): Boolean = false

    override suspend fun open(
        uri: Uri,
        metadata: DocumentMetadata,
        password: String?
    ): LoadResult<DocumentSession> = LoadResult.Failure(
        DocumentError.EngineUnavailable(
            userTitle = "Can't open this file",
            userMessage = "This format isn't supported yet. High-fidelity Office rendering is scheduled for Phase 6.",
            diagnostic = "OfficeEngineBoundary is a Level 0 placeholder pending verified engine licensing."
        )
    )
}
