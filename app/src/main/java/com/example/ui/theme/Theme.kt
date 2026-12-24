package com.example.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.view.WindowCompat
import com.example.data.local.AppSettings
import com.example.util.AppVisualPreferences
import com.example.util.LocaleHelper
import com.example.util.LocalAppPreferences

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

enum class AppThemeMode {
    SYSTEM,
    LIGHT,
    BLACK,
    GOLDEN
}

val LocalIsGoldenTheme = compositionLocalOf { false }
val LocalIsDarkTheme = compositionLocalOf { true }

val LinkUpDarkColorScheme = darkColorScheme(
    primary = DarkElectricBlue,
    onPrimary = Color.White,
    primaryContainer = DarkElevatedSurface,
    onPrimaryContainer = DarkCyan,
    secondary = DarkCyan,
    onSecondary = DarkPrimaryBackground,
    secondaryContainer = DarkSurface,
    onSecondaryContainer = DarkPrimaryText,
    tertiary = DarkPremiumAccent,
    onTertiary = Color.White,
    background = DarkPrimaryBackground,
    onBackground = DarkPrimaryText,
    surface = DarkSurface,
    onSurface = DarkPrimaryText,
    surfaceVariant = DarkElevatedSurface,
    onSurfaceVariant = DarkSecondaryText,
    outline = DarkDivider,
    error = DarkError,
    onError = Color.White
)

val LinkUpGoldenColorScheme = darkColorScheme(
    primary = GoldenPrimary,
    onPrimary = GoldenOnPrimary,
    primaryContainer = GoldenElevatedSurface,
    onPrimaryContainer = GoldenMetallicLight,
    secondary = GoldenChampagne,
    onSecondary = GoldenOnPrimary,
    secondaryContainer = GoldenSecondaryBackground,
    onSecondaryContainer = GoldenSoftText,
    tertiary = GoldenMetallicLight,
    onTertiary = GoldenOnPrimary,
    background = GoldenPrimaryBackground,
    onBackground = GoldenText,
    surface = GoldenSurface,
    onSurface = GoldenText,
    surfaceVariant = GoldenElevatedSurface,
    onSurfaceVariant = GoldenSoftText,
    outline = GoldenDivider,
    error = DarkError,
    onError = Color.White
)

val LinkUpLightColorScheme = lightColorScheme(
    primary = LightPrimaryBlue,
    onPrimary = Color.White,
    primaryContainer = LightSecondarySurface,
    onPrimaryContainer = LightDeepBlue,
    secondary = LightCyan,
    onSecondary = LightPrimaryText,
    secondaryContainer = LightSecondarySurface,
    onSecondaryContainer = LightDeepBlue,
    tertiary = LightPremiumAccent,
    onTertiary = Color.White,
    background = LightBackground,
    onBackground = LightPrimaryText,
    surface = LightSurface,
    onSurface = LightPrimaryText,
    surfaceVariant = LightSecondarySurface,
    onSurfaceVariant = LightSecondaryText,
    outline = LightDivider,
    error = LightError,
    onError = Color.White
)

/** Luxury metallic-to-champagne gold brush for primary buttons, rings, and highlights. */
fun goldenGradientBrush(): Brush = Brush.linearGradient(GoldenGradientColors)

@Composable
private fun animateColorScheme(
    target: ColorScheme,
    animate: Boolean
): ColorScheme {
    if (!animate) return target
    val spec = remember { tween<Color>(durationMillis = 280) }
    val primary by animateColorAsState(target.primary, spec, label = "theme_primary")
    val onPrimary by animateColorAsState(target.onPrimary, spec, label = "theme_on_primary")
    val primaryContainer by animateColorAsState(target.primaryContainer, spec, label = "theme_primary_container")
    val onPrimaryContainer by animateColorAsState(target.onPrimaryContainer, spec, label = "theme_on_primary_container")
    val secondary by animateColorAsState(target.secondary, spec, label = "theme_secondary")
    val onSecondary by animateColorAsState(target.onSecondary, spec, label = "theme_on_secondary")
    val secondaryContainer by animateColorAsState(target.secondaryContainer, spec, label = "theme_secondary_container")
    val onSecondaryContainer by animateColorAsState(target.onSecondaryContainer, spec, label = "theme_on_secondary_container")
    val tertiary by animateColorAsState(target.tertiary, spec, label = "theme_tertiary")
    val background by animateColorAsState(target.background, spec, label = "theme_bg")
    val onBackground by animateColorAsState(target.onBackground, spec, label = "theme_on_bg")
    val surface by animateColorAsState(target.surface, spec, label = "theme_surface")
    val onSurface by animateColorAsState(target.onSurface, spec, label = "theme_on_surface")
    val surfaceVariant by animateColorAsState(target.surfaceVariant, spec, label = "theme_surface_variant")
    val onSurfaceVariant by animateColorAsState(target.onSurfaceVariant, spec, label = "theme_on_surface_variant")
    val outline by animateColorAsState(target.outline, spec, label = "theme_outline")
    return target.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiary,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = onSurfaceVariant,
        outline = outline
    )
}

@Composable
fun LinkUpTheme(
    themeMode: AppThemeMode = AppThemeMode.BLACK,
    appSettings: AppSettings = AppSettings(themeMode = themeMode),
    content: @Composable () -> Unit
) {
    val isGolden = themeMode == AppThemeMode.GOLDEN
    val isDark = when (themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.BLACK -> true
        AppThemeMode.GOLDEN -> true
    }

    val selectedAccent = if (isGolden) GoldenPrimary else Color(appSettings.accentColorArgb)

    val targetColorScheme = when {
        isGolden -> LinkUpGoldenColorScheme
        isDark -> LinkUpDarkColorScheme.copy(
            primary = selectedAccent,
            secondary = selectedAccent.copy(alpha = 0.85f),
            onPrimaryContainer = selectedAccent
        )
        else -> LinkUpLightColorScheme.copy(
            primary = selectedAccent,
            secondary = selectedAccent.copy(alpha = 0.85f),
            onPrimaryContainer = selectedAccent
        )
    }

    val colorScheme = animateColorScheme(
        target = targetColorScheme,
        animate = appSettings.animationsEnabled
    )

    val baseContext = LocalContext.current
    val localizedContext = remember(baseContext, appSettings.languageTag) {
        LocaleHelper.applyLocaleToContext(baseContext, appSettings.languageTag)
    }
    val localizedConfig = localizedContext.resources.configuration
    val layoutDir = if (LocaleHelper.isRtl(appSettings.languageTag)) {
        LayoutDirection.Rtl
    } else {
        LayoutDirection.Ltr
    }

    val baseDensity = LocalDensity.current
    val scaledDensity = remember(baseDensity, appSettings.fontScale) {
        Density(
            density = baseDensity.density,
            fontScale = baseDensity.fontScale * appSettings.fontScale
        )
    }

    val visualPrefs = remember(appSettings, selectedAccent, isGolden) {
        AppVisualPreferences(
            accentColor = selectedAccent,
            frostedGlassEnabled = appSettings.frostedGlassEnabled,
            animatedWavesEnabled = appSettings.animatedWavesEnabled,
            animationsEnabled = appSettings.animationsEnabled,
            hapticFeedbackEnabled = appSettings.hapticFeedbackEnabled,
            showFileExtensions = appSettings.showFileExtensions,
            displayFileSizes = appSettings.displayFileSizes,
            is24HourTime = appSettings.is24HourTime,
            dateFormatPattern = appSettings.dateFormatPattern,
            languageTag = appSettings.languageTag,
            isGoldenTheme = isGolden
        )
    }

    val activityResultRegistryOwner = LocalActivityResultRegistryOwner.current
    val onBackPressedDispatcherOwner = LocalOnBackPressedDispatcherOwner.current

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = baseContext.findActivity()?.window
            if (window != null) {
                @Suppress("DEPRECATION")
                window.statusBarColor = targetColorScheme.background.toArgb()
                @Suppress("DEPRECATION")
                window.navigationBarColor = targetColorScheme.background.toArgb()
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !isDark
                controller.isAppearanceLightNavigationBars = !isDark
                val targetDir = if (layoutDir == LayoutDirection.Rtl) {
                    android.view.View.LAYOUT_DIRECTION_RTL
                } else {
                    android.view.View.LAYOUT_DIRECTION_LTR
                }
                if (window.decorView.layoutDirection != targetDir) {
                    window.decorView.layoutDirection = targetDir
                }
            }
        }
    }

    val providedLocals = buildList<ProvidedValue<*>> {
        add(LocalContext provides localizedContext)
        add(LocalConfiguration provides localizedConfig)
        add(LocalLayoutDirection provides layoutDir)
        add(LocalDensity provides scaledDensity)
        add(LocalAppPreferences provides visualPrefs)
        add(LocalIsGoldenTheme provides isGolden)
        add(LocalIsDarkTheme provides isDark)
        if (activityResultRegistryOwner != null) {
            add(LocalActivityResultRegistryOwner provides activityResultRegistryOwner)
        }
        if (onBackPressedDispatcherOwner != null) {
            add(LocalOnBackPressedDispatcherOwner provides onBackPressedDispatcherOwner)
        }
    }.toTypedArray()

    CompositionLocalProvider(*providedLocals) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
