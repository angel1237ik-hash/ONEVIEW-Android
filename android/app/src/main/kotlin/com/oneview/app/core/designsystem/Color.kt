package com.oneview.app.core.designsystem

import androidx.compose.ui.graphics.Color
import com.oneview.app.core.model.DocumentCategory

// Dark mode palette (default)
val DarkBackground = Color(0xFF0B0F1A)
val DarkSurface = Color(0xFF141B2B)
val DarkElevated = Color(0xFF1D273B)
val DarkAccentBlue = Color(0xFF3478F6)
val DarkAccentViolet = Color(0xFF8B5CF6)
val DarkTextPrimary = Color(0xFFF5F7FF)
val DarkTextSecondary = Color(0xFF94A3B8)
val DarkDivider = Color(0xFF263044)

// Light mode palette
val LightBackground = Color(0xFFF6F8FC)
val LightSurface = Color(0xFFFFFFFF)
val LightElevated = Color(0xFFEEF2FA)
val LightAccentBlue = Color(0xFF2563EB)
val LightAccentViolet = Color(0xFF7C3AED)
val LightTextPrimary = Color(0xFF111827)
val LightTextSecondary = Color(0xFF64748B)
val LightDivider = Color(0xFFE2E8F0)

// Semantic
val SemanticSuccess = Color(0xFF22C55E)
val SemanticWarning = Color(0xFFF59E0B)
val SemanticError = Color(0xFFEF4444)

// Document identification colors (never used to tint entire app chrome)
fun DocumentCategory.accentColor(): Color = when (this) {
    DocumentCategory.PDF -> Color(0xFFEF4444)
    DocumentCategory.WORD -> Color(0xFF2563EB)
    DocumentCategory.SPREADSHEET -> Color(0xFF16A34A)
    DocumentCategory.PRESENTATION -> Color(0xFFEA580C)
    DocumentCategory.EBOOK -> Color(0xFF8B5CF6)
    DocumentCategory.IMAGE -> Color(0xFF06B6D4)
    DocumentCategory.TEXT -> Color(0xFF64748B)
    DocumentCategory.AUDIO -> Color(0xFFDB2777)
    DocumentCategory.VIDEO -> Color(0xFFE11D48)
    DocumentCategory.ARCHIVE -> Color(0xFF475569)
    DocumentCategory.WEB -> Color(0xFF06B6D4)
    DocumentCategory.EMAIL -> Color(0xFF2563EB)
    DocumentCategory.PUBLISHING -> Color(0xFF8B5CF6)
    DocumentCategory.OTHER -> Color(0xFF64748B)
}
