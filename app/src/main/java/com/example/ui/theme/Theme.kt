package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

data class AermSemanticColors(
    val hairline: Color,
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val priorityAccent: Color,
    val priorityContainer: Color,
    val workspaceAccent: Color,
    val workspaceContainer: Color,
    val subtleSurface: Color
)

val LocalAermColors = staticCompositionLocalOf {
    AermSemanticColors(
        hairline = AermLightBorder,
        success = EmeraldCompleted,
        successContainer = EmeraldSoftLight,
        warning = AmberOngoing,
        warningContainer = AmberSoftLight,
        priorityAccent = PriorityHighlightLight,
        priorityContainer = PrioritySoftLight,
        workspaceAccent = CobaltPrimary,
        workspaceContainer = CobaltContainerLight,
        subtleSurface = AermLightSurfaceVariant
    )
}

private val AermShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun AermTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val primaryAccent = if (darkTheme) CobaltPrimaryDark else CobaltPrimary
    val primaryContainer = if (darkTheme) CobaltContainerDark else CobaltContainerLight
    val secondaryAccent = if (darkTheme) IndigoSecondaryDark else IndigoSecondary

    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = primaryAccent,
            onPrimary = Color(0xFF041122),
            primaryContainer = primaryContainer,
            onPrimaryContainer = AermDarkInk,
            secondary = secondaryAccent,
            onSecondary = Color.White,
            background = AermDarkCanvas,
            onBackground = AermDarkInk,
            surface = AermDarkSurface,
            onSurface = AermDarkInk,
            surfaceVariant = AermDarkSurfaceVariant,
            onSurfaceVariant = AermDarkInkSecondary,
            outline = AermDarkBorder,
            outlineVariant = AermDarkBorder,
            error = CrimsonError,
            errorContainer = CrimsonSoftDark,
            onError = Color.White
        )
    } else {
        lightColorScheme(
            primary = primaryAccent,
            onPrimary = Color.White,
            primaryContainer = primaryContainer,
            onPrimaryContainer = AermLightInk,
            secondary = secondaryAccent,
            onSecondary = Color.White,
            background = AermLightCanvas,
            onBackground = AermLightInk,
            surface = AermLightSurface,
            onSurface = AermLightInk,
            surfaceVariant = AermLightSurfaceVariant,
            onSurfaceVariant = AermLightInkSecondary,
            outline = AermLightBorder,
            outlineVariant = AermLightBorder,
            error = CrimsonError,
            errorContainer = CrimsonSoftLight,
            onError = Color.White
        )
    }

    val semanticColors = if (darkTheme) {
        AermSemanticColors(
            hairline = AermDarkBorder,
            success = EmeraldCompleted,
            successContainer = EmeraldSoftDark,
            warning = AmberOngoing,
            warningContainer = AmberSoftDark,
            priorityAccent = PriorityHighlightDark,
            priorityContainer = PrioritySoftDark,
            workspaceAccent = primaryAccent,
            workspaceContainer = primaryContainer,
            subtleSurface = AermDarkSurfaceVariant
        )
    } else {
        AermSemanticColors(
            hairline = AermLightBorder,
            success = EmeraldCompleted,
            successContainer = EmeraldSoftLight,
            warning = AmberOngoing,
            warningContainer = AmberSoftLight,
            priorityAccent = PriorityHighlightLight,
            priorityContainer = PrioritySoftLight,
            workspaceAccent = primaryAccent,
            workspaceContainer = primaryContainer,
            subtleSurface = AermLightSurfaceVariant
        )
    }

    CompositionLocalProvider(LocalAermColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AermTypography,
            shapes = AermShapes,
            content = content
        )
    }
}
