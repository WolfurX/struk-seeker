package app.struk.seeker.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.unit.dp

/** The one corner radius for surfaces, and the inner radius for marks that sit inside one. */
val SurfaceRadius = 8.dp
val InnerRadius = 4.dp
val SurfaceShape = RoundedCornerShape(SurfaceRadius)
val InnerShape = RoundedCornerShape(InnerRadius)

/** No dynamic colour: the brand palette stays, light or dark with the system. */
@Composable
fun StrukTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val c = if (darkTheme) DarkStruk else LightStruk
    val base = if (darkTheme) darkColorScheme() else lightColorScheme()
    val scheme = base.copy(
        primary = c.ink,
        onPrimary = c.onInk,
        primaryContainer = c.paper,
        onPrimaryContainer = c.ink,
        secondary = c.accent,
        onSecondary = c.onAccent,
        secondaryContainer = c.paper,
        onSecondaryContainer = c.ink,
        tertiary = c.accent,
        onTertiary = c.onAccent,
        background = c.ground,
        onBackground = c.ink,
        surface = c.ground,
        onSurface = c.ink,
        surfaceVariant = c.paper,
        onSurfaceVariant = c.muted,
        surfaceTint = c.paper,
        surfaceBright = c.paper,
        surfaceDim = c.ground,
        surfaceContainerLowest = c.paper,
        surfaceContainerLow = c.paper,
        surfaceContainer = c.paper,
        surfaceContainerHigh = c.paper,
        surfaceContainerHighest = c.paper,
        inverseSurface = c.ink,
        inverseOnSurface = c.onInk,
        inversePrimary = c.accent,
        outline = c.outline,
        outlineVariant = c.line,
        error = c.bad,
        onError = c.onInk,
        scrim = androidx.compose.ui.graphics.Color.Black,
    )
    CompositionLocalProvider(LocalStrukColors provides c) {
        MaterialTheme(
            colorScheme = scheme,
            typography = Typography,
            shapes = Shapes(
                extraSmall = InnerShape,
                small = SurfaceShape,
                medium = SurfaceShape,
                large = SurfaceShape,
                extraLarge = SurfaceShape,
            ),
            content = content,
        )
    }
}

val strukColors: StrukColors
    @Composable @ReadOnlyComposable get() = LocalStrukColors.current
