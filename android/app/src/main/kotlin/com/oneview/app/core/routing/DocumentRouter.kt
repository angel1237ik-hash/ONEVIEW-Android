package com.oneview.app.core.routing

import android.net.Uri
import com.oneview.app.core.detection.FileDetector
import com.oneview.app.core.document.DocumentEngine
import com.oneview.app.core.document.DocumentSession
import com.oneview.app.core.model.DocumentError
import com.oneview.app.core.model.DocumentMetadata
import com.oneview.app.core.model.LoadResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class RoutedDocument(
    val metadata: DocumentMetadata,
    val session: DocumentSession
)

/**
 * Central document router: inspects URI metadata, chooses a verified engine,
 * opens the document off the main thread, and returns honest LoadResult states
 * while preserving inspected DocumentMetadata across both success and failure.
 */
class DocumentRouter(
    private val detector: FileDetector,
    private val engines: List<DocumentEngine>
) {
    suspend fun routeAndOpen(
        uri: Uri,
        password: String? = null
    ): LoadResult<RoutedDocument> = withContext(Dispatchers.IO) {
        var metadata: DocumentMetadata? = null
        try {
            val inspected = detector.inspect(uri)
            metadata = inspected

            if (inspected.sizeBytes == 0L) {
                return@withContext LoadResult.Failure(
                    error = DocumentError.EmptyDocument(
                        diagnostic = "ext=${inspected.extension}, mime=${inspected.detectedMimeType}"
                    ),
                    metadata = inspected
                )
            }

            val engine = engines.firstOrNull { it.canHandle(inspected) }
                ?: return@withContext LoadResult.Failure(
                    error = DocumentError.UnsupportedFormat(
                        userTitle = "Can't open this file",
                        userMessage = inspected.format?.knownLimitations
                            ?: "This format isn't supported yet.",
                        diagnostic = "ext=${inspected.extension}, mime=${inspected.detectedMimeType}, engine=${inspected.engineId}"
                    ),
                    metadata = inspected
                )

            detector.protection(uri, inspected)?.let { reason ->
                return@withContext LoadResult.Failure(DocumentError.UnsupportedFormat(userTitle = "Copy-protected file", userMessage = reason, diagnostic = "protected"), inspected)
            }

            when (val result = engine.open(uri, inspected, password)) {
                is LoadResult.Success -> LoadResult.Success(RoutedDocument(inspected, result.data))
                is LoadResult.Failure -> result.copy(metadata = result.metadata ?: inspected)
                LoadResult.Loading -> LoadResult.Loading
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (se: SecurityException) {
            LoadResult.Failure(DocumentError.PermissionDenied(diagnostic = se.message), metadata)
        } catch (oom: OutOfMemoryError) {
            LoadResult.Failure(DocumentError.FileTooLarge(diagnostic = oom.message), metadata)
        } catch (t: Throwable) {
            LoadResult.Failure(DocumentError.CorruptedDocument(diagnostic = t.message), metadata)
        }
    }
}
