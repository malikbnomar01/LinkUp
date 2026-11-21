package com.example.util

import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import java.util.Locale

private class LocalizedContextWrapper(
    base: Context,
    private val resContext: Context
) : ContextWrapper(base) {
    override fun getResources(): Resources = resContext.resources
    override fun getAssets(): AssetManager = resContext.assets
}

object LocaleHelper {

    fun toLocale(languageTag: String): Locale {
        return when (languageTag.lowercase()) {
            "zh" -> Locale.SIMPLIFIED_CHINESE
            "pt" -> Locale("pt", "BR")
            "es" -> Locale("es", "ES")
            "fr" -> Locale("fr", "FR")
            "de" -> Locale("de", "DE")
            "ja" -> Locale.JAPAN
            "ar" -> Locale("ar")
            "it" -> Locale.ITALY
            "ru" -> Locale("ru", "RU")
            else -> Locale.US
        }
    }

    fun applyLocaleToContext(baseContext: Context, languageTag: String): Context {
        val locale = toLocale(languageTag)
        Locale.setDefault(locale)
        val config = Configuration(baseContext.resources.configuration)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            config.setLocales(LocaleList(locale))
        } else {
            @Suppress("DEPRECATION")
            config.locale = locale
        }
        config.setLayoutDirection(locale)
        val configContext = baseContext.createConfigurationContext(config)
        return LocalizedContextWrapper(baseContext, configContext)
    }

    fun getLanguageDisplayName(languageTag: String): String {
        return com.example.data.local.AppSettings.SUPPORTED_LANGUAGES
            .firstOrNull { it.first.equals(languageTag, ignoreCase = true) }
            ?.second
            ?: "English (United States)"
    }
}
