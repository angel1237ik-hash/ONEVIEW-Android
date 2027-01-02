package com.oneview.app

import android.app.Application
import com.oneview.app.core.database.OneViewDatabase
import com.oneview.app.core.database.PreferencesStore
import com.oneview.app.core.detection.FileDetector
import com.oneview.app.core.routing.DocumentRouter
import com.oneview.app.engines.archive.ArchiveDocumentEngine
import com.oneview.app.engines.epub.EpubDocumentEngine
import com.oneview.app.engines.extra.ExtraFormatsEngine
import com.oneview.app.engines.image.ImageDocumentEngine
import com.oneview.app.engines.legacy.BinaryFallbackEngine
import com.oneview.app.engines.legacy.ConvertedDocumentEngine
import com.oneview.app.engines.media.MediaDocumentEngine
import com.oneview.app.engines.office.OfficeDocumentEngine
import com.oneview.app.engines.pdf.PdfDocumentEngine
import com.oneview.app.engines.text.TextDocumentEngine
import com.oneview.app.engines.web.RichWebDocumentEngine

/**
 * Lightweight manual service container hosting all offline-first ONEVIEW engines.
 */
class OneViewApplication : Application() {

    val database: OneViewDatabase by lazy { OneViewDatabase.getInstance(this) }
    val preferencesStore: PreferencesStore by lazy { PreferencesStore(this) }
    val fileDetector: FileDetector by lazy { FileDetector(contentResolver) }

    override fun onCreate() {
        super.onCreate()
        Thread({
            com.oneview.app.core.storage.UriDocumentAccess.clearTempFiles(cacheDir)
        }, "oneview-cache-cleanup").apply {
            isDaemon = true
            start()
        }
    }

    val documentRouter: DocumentRouter by lazy {
        DocumentRouter(
            detector = fileDetector,
            engines = listOf(
                PdfDocumentEngine(contentResolver, cacheDir),
                TextDocumentEngine(contentResolver),
                RichWebDocumentEngine(contentResolver),
                ImageDocumentEngine(contentResolver, cacheDir),
                OfficeDocumentEngine(contentResolver),
                EpubDocumentEngine(contentResolver),
                ArchiveDocumentEngine(contentResolver),
                ConvertedDocumentEngine(contentResolver),
                MediaDocumentEngine(this),
                ExtraFormatsEngine(contentResolver, cacheDir, TextDocumentEngine(contentResolver), BinaryFallbackEngine(contentResolver)),
                BinaryFallbackEngine(contentResolver)
            )
        )
    }
}
