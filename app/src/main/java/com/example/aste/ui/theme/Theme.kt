package com.example.aste.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val LightColorScheme = lightColorScheme(
    primary = Primary40,
    onPrimary = OnPrimary100,
    primaryContainer = PrimaryContainer90,
    onPrimaryContainer = OnPrimaryContainer10,
    secondary = Secondary40,
    onSecondary = OnSecondary100,
    secondaryContainer = SecondaryContainer90,
    onSecondaryContainer = OnSecondaryContainer10,
    tertiary = Tertiary40,
    onTertiary = OnTertiary100,
    tertiaryContainer = TertiaryContainer90,
    onTertiaryContainer = OnTertiaryContainer10,
    error = Error40,
    onError = OnError100,
    errorContainer = ErrorContainer90,
    onErrorContainer = OnErrorContainer10,
    background = Background99,
    onBackground = OnBackground10,
    surface = Surface99,
    onSurface = OnSurface10,
    surfaceVariant = SurfaceVariant90,
    onSurfaceVariant = OnSurfaceVariant30,
    outline = Outline50,
    outlineVariant = OutlineVariant80
)

private val DarkColorScheme = darkColorScheme(
    primary = Primary80,
    onPrimary = OnPrimary20,
    primaryContainer = PrimaryContainer30,
    onPrimaryContainer = OnPrimaryContainer90,
    secondary = Secondary80,
    onSecondary = OnSecondary20,
    secondaryContainer = SecondaryContainer30,
    onSecondaryContainer = OnSecondaryContainer90,
    tertiary = Tertiary80,
    onTertiary = OnTertiary20,
    tertiaryContainer = TertiaryContainer30,
    onTertiaryContainer = OnTertiaryContainer90,
    error = Error80,
    onError = OnError20,
    errorContainer = ErrorContainer30,
    onErrorContainer = OnErrorContainer90,
    background = Background10,
    onBackground = OnBackground90,
    surface = Surface10,
    onSurface = OnSurface90,
    surfaceVariant = SurfaceVariant30,
    onSurfaceVariant = OnSurfaceVariant80,
    outline = Outline60,
    outlineVariant = OutlineVariant30
)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun AsteTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    // Dynamic color is available on Android 12+
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context.findActivity()
            activity?.window?.let { window ->
                try {
                    // All screens currently render on dark surfaces regardless of system theme,
                    // so keep status/navigation bar icons light for legibility.
                    val controller = WindowCompat.getInsetsController(window, view)
                    controller.isAppearanceLightStatusBars = false
                    controller.isAppearanceLightNavigationBars = false
                } catch (_: Exception) {
                    // Safe fallback
                }
            }
        }
    }

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        typography = Typography,
        shapes = Shapes,
        content = content
    )
}
