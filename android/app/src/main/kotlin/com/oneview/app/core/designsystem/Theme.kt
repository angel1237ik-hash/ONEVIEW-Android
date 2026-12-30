package com.oneview.app.core.designsystem

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.oneview.app.core.model.AccentChoice
import com.oneview.app.core.model.ThemeMode

@Immutable
data class OneViewExtraColors(
    val elevatedSurface: Color,
    val divider: Color,
    val secondaryText: Color,
    val success: Color = SemanticSuccess,
    val warning: Color = SemanticWarning,
    val error: Color = SemanticError
)

val LocalOneViewColors = staticCompositionLocalOf {
    OneViewExtraColors(
        elevatedSurface = DarkElevated,
        divider = DarkDivider,
        secondaryText = DarkTextSecondary
    )
}

private val OneViewTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 23.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 21.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

private val OneViewShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun OneViewTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    accentChoice: AccentChoice = AccentChoice.BLUE,
    content: @Composable () -> Unit
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }

    val colorScheme = if (dark) {
        darkColorScheme(
            primary = if (accentChoice == AccentChoice.VIOLET) DarkAccentViolet else DarkAccentBlue,
            secondary = DarkAccentViolet,
            background = DarkBackground,
            surface = DarkSurface,
            surfaceVariant = DarkElevated,
            onPrimary = Color.White,
            onBackground = DarkTextPrimary,
            onSurface = DarkTextPrimary,
            onSurfaceVariant = DarkTextSecondary,
            outline = DarkDivider,
            error = SemanticError
        )
    } else {
        lightColorScheme(
            primary = if (accentChoice == AccentChoice.VIOLET) LightAccentViolet else LightAccentBlue,
            secondary = LightAccentViolet,
            background = LightBackground,
            surface = LightSurface,
            surfaceVariant = LightElevated,
            onPrimary = Color.White,
            onBackground = LightTextPrimary,
            onSurface = LightTextPrimary,
            onSurfaceVariant = LightTextSecondary,
            outline = LightDivider,
            error = SemanticError
        )
    }

    val extra = if (dark) {
        OneViewExtraColors(
            elevatedSurface = DarkElevated,
            divider = DarkDivider,
            secondaryText = DarkTextSecondary
        )
    } else {
        OneViewExtraColors(
            elevatedSurface = LightElevated,
            divider = LightDivider,
            secondaryText = LightTextSecondary
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !dark
            insetsController.isAppearanceLightNavigationBars = !dark
        }
    }

    CompositionLocalProvider(LocalOneViewColors provides extra) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = OneViewTypography,
            shapes = OneViewShapes,
            content = content
        )
    }
}
