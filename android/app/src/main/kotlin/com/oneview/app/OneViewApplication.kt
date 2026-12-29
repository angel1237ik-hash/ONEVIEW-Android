package com.oneview.app

import android.app.Application
import com.oneview.app.core.database.OneViewDatabase
import com.oneview.app.core.database.PreferencesStore
import com.oneview.app.core.detection.FileDetector
import com.oneview.app.core.routing.DocumentRouter
import com.oneview.app.engines.image.ImageDocumentEngine
import com.oneview.app.engines.office.OfficeEngineBoundary
import com.oneview.app.engines.pdf.PdfDocumentEngine
import com.oneview.app.engines.text.TextDocumentEngine

/**
 * Lightweight manual service container — keeps Milestone 1 free of heavy DI codegen
 * while keeping engine boundaries cleanly injectable for future modules.
 */
class OneViewApplication : Application() {

    val database: OneViewDatabase by lazy { OneViewDatabase.getInstance(this) }
    val preferencesStore: PreferencesStore by lazy { PreferencesStore(this) }
    val fileDetector: FileDetector by lazy { FileDetector(contentResolver) }

    val documentRouter: DocumentRouter by lazy {
        DocumentRouter(
            detector = fileDetector,
            engines = listOf(
                PdfDocumentEngine(contentResolver, cacheDir),
                TextDocumentEngine(contentResolver),
                ImageDocumentEngine(contentResolver),
                OfficeEngineBoundary()
            )
        )
    }
}
