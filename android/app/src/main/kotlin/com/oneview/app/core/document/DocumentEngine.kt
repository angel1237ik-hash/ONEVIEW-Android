package com.oneview.app.core.document

import android.net.Uri
import com.oneview.app.core.model.CapabilityLevel
import com.oneview.app.core.model.DocumentMetadata
import com.oneview.app.core.model.EngineId
import com.oneview.app.core.model.LoadResult
import java.io.Closeable

/**
 * Common contract implemented by every ONEVIEW rendering engine.
 * New engines can be plugged into DocumentRouter without rewriting unrelated screens.
 */
interface DocumentEngine {
    val engineId: EngineId
    val displayName: String
    val capabilityLevel: CapabilityLevel
    val supportedExtensions: Set<String>
    val isEditable: Boolean

    fun canHandle(metadata: DocumentMetadata): Boolean

    suspend fun open(
        uri: Uri,
        metadata: DocumentMetadata,
        password: String? = null
    ): LoadResult<DocumentSession>
}

interface DocumentSession : Closeable {
    val metadata: DocumentMetadata
    val engineId: EngineId
    val pageCount: Int
    val supportsSearch: Boolean
    val supportsPassword: Boolean
}
