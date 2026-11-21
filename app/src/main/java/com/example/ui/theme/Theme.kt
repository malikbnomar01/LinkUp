package com.example.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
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
    BLACK
}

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

@Composable
fun LinkUpTheme(
    themeMode: AppThemeMode = AppThemeMode.BLACK,
    appSettings: AppSettings = AppSettings(themeMode = themeMode),
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.BLACK -> true
    }

    val selectedAccent = Color(appSettings.accentColorArgb)

    val colorScheme = if (isDark) {
        LinkUpDarkColorScheme.copy(
            primary = selectedAccent,
            secondary = selectedAccent.copy(alpha = 0.85f),
            onPrimaryContainer = selectedAccent
        )
    } else {
        LinkUpLightColorScheme.copy(
            primary = selectedAccent,
            secondary = selectedAccent.copy(alpha = 0.85f),
            onPrimaryContainer = selectedAccent
        )
    }

    val baseContext = LocalContext.current
    val localizedContext = remember(baseContext, appSettings.languageTag) {
        LocaleHelper.applyLocaleToContext(baseContext, appSettings.languageTag)
    }
    val localizedConfig = localizedContext.resources.configuration
    val layoutDir = if (appSettings.languageTag.equals("ar", ignoreCase = true)) {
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

    val visualPrefs = remember(appSettings, selectedAccent) {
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
            languageTag = appSettings.languageTag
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
                window.statusBarColor = colorScheme.background.toArgb()
                @Suppress("DEPRECATION")
                window.navigationBarColor = colorScheme.background.toArgb()
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !isDark
                controller.isAppearanceLightNavigationBars = !isDark
            }
        }
    }

    val providedLocals = buildList<ProvidedValue<*>> {
        add(LocalContext provides localizedContext)
        add(LocalConfiguration provides localizedConfig)
        add(LocalLayoutDirection provides layoutDir)
        add(LocalDensity provides scaledDensity)
        add(LocalAppPreferences provides visualPrefs)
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
