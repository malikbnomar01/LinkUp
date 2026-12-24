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

    private const val PREFS_NAME = "linkup_preferences"
    private const val KEY_LANGUAGE_TAG = "app_language_tag"

    fun normalizeLanguageTag(rawTag: String?): String {
        val clean = rawTag?.trim().orEmpty()
        if (clean.isEmpty()) return "en"
        return com.example.data.local.AppSettings.SUPPORTED_LANGUAGES
            .firstOrNull { it.first.equals(clean, ignoreCase = true) }
            ?.first
            ?: com.example.data.local.AppSettings.SUPPORTED_LANGUAGES
                .firstOrNull { it.first.substringBefore('-').equals(clean.substringBefore('-'), ignoreCase = true) }
                ?.first
            ?: "en"
    }

    fun isRtl(languageTag: String): Boolean {
        val base = normalizeLanguageTag(languageTag).substringBefore('-').lowercase(Locale.ROOT)
        return base == "ar"
    }

    fun toLocale(languageTag: String): Locale {
        return when (normalizeLanguageTag(languageTag)) {
            "en" -> Locale.ENGLISH
            "fr" -> Locale.FRENCH
            "ar" -> Locale("ar")
            "es" -> Locale("es")
            "de" -> Locale.GERMAN
            "it" -> Locale.ITALIAN
            "ru" -> Locale("ru")
            "bg" -> Locale("bg")
            else -> Locale.ENGLISH
        }
    }

    fun persistLanguageTagSync(context: Context, languageTag: String) {
        val normalized = normalizeLanguageTag(languageTag)
        Locale.setDefault(toLocale(normalized))
        val target = context.applicationContext ?: context
        target.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANGUAGE_TAG, normalized)
            .apply()
    }

    fun getPersistedLanguageTag(context: Context): String {
        val target = context.applicationContext ?: context
        val prefs = target.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val stored = prefs.getString(KEY_LANGUAGE_TAG, "en")
        val normalized = normalizeLanguageTag(stored)
        if (!stored.isNullOrBlank() && !stored.equals(normalized, ignoreCase = true)) {
            prefs.edit().putString(KEY_LANGUAGE_TAG, normalized).apply()
        }
        return normalized
    }

    fun withPersistedLocale(baseContext: Context): Context {
        return applyLocaleToContext(baseContext, getPersistedLanguageTag(baseContext))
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
        val normalized = normalizeLanguageTag(languageTag)
        return com.example.data.local.AppSettings.SUPPORTED_LANGUAGES
            .firstOrNull { it.first.equals(normalized, ignoreCase = true) }
            ?.second
            ?: "English"
    }
}
