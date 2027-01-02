package com.oneview.app.core.designsystem

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.TextSnippet
import androidx.compose.ui.graphics.vector.ImageVector
import com.oneview.app.core.model.DocumentCategory

/** One icon per file category, shared by the Home tiles and the file lists. */
@Suppress("DEPRECATION")
fun DocumentCategory.icon(): ImageVector = when (this) {
    DocumentCategory.PDF -> Icons.Outlined.PictureAsPdf
    DocumentCategory.WORD, DocumentCategory.PUBLISHING -> Icons.Outlined.Description
    DocumentCategory.SPREADSHEET -> Icons.Outlined.TableChart
    DocumentCategory.PRESENTATION -> Icons.Outlined.Slideshow
    DocumentCategory.EBOOK -> Icons.Outlined.MenuBook
    DocumentCategory.IMAGE -> Icons.Outlined.Image
    DocumentCategory.TEXT -> Icons.Outlined.TextSnippet
    DocumentCategory.AUDIO -> Icons.Outlined.MusicNote
    DocumentCategory.VIDEO -> Icons.Outlined.Movie
    DocumentCategory.ARCHIVE -> Icons.Outlined.FolderZip
    DocumentCategory.WEB -> Icons.Outlined.Language
    DocumentCategory.EMAIL -> Icons.Outlined.Email
    DocumentCategory.OTHER -> Icons.Outlined.InsertDriveFile
}
