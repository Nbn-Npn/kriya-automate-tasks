package com.automatetasks.app.i18n

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * Lightweight per-app locale manager with zero AppCompat dependency.
 * Uses Android 13+ [LocaleManager] when available and falls back to a
 * [Configuration] context wrapper on API 26-32.
 */
object LocaleController {

    private const val PREFS_NAME = "automate_locale_prefs"
    private const val KEY_LANGUAGE_TAG = "language_tag"
    private const val SYSTEM_TAG = "system"

    val SUPPORTED_LOCALES: List<String> = listOf("system", "en", "de", "ar", "he")

    private val RTL_LANGUAGE_CODES: Set<String> = setOf("ar", "he", "iw", "fa", "ur")

    fun applyAppLocale(context: Context, languageTag: String) {
        val normalized = normalizeTag(languageTag)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANGUAGE_TAG, normalized)
            .apply()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val localeManager = context.getSystemService(LocaleManager::class.java)
            if (localeManager != null) {
                localeManager.applicationLocales = if (normalized == SYSTEM_TAG) {
                    LocaleList.getEmptyLocaleList()
                } else {
                    LocaleList.forLanguageTags(normalized)
                }
            }
        }
    }

    fun wrapContextForLegacyApi(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return base
        }
        val tag = getSavedLanguageTag(base)
        if (tag == SYSTEM_TAG) {
            return base
        }
        val locale = Locale.forLanguageTag(tag)
        val config = Configuration(base.resources.configuration).apply {
            setLocale(locale)
            setLayoutDirection(locale)
        }
        return base.createConfigurationContext(config)
    }

    fun getActiveLanguageTag(context: Context): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val appLocales = context.getSystemService(LocaleManager::class.java)?.applicationLocales
            if (appLocales != null) {
                if (appLocales.isEmpty) {
                    return SYSTEM_TAG
                }
                val firstLocale = appLocales[0]
                if (firstLocale != null) {
                    return normalizeTag(firstLocale.toLanguageTag())
                }
            }
        }
        return getSavedLanguageTag(context)
    }

    fun isRtlLanguage(languageTag: String): Boolean {
        val primarySubtag = languageTag.trim()
            .lowercase(Locale.ROOT)
            .substringBefore('-')
            .substringBefore('_')
        return primarySubtag in RTL_LANGUAGE_CODES
    }

    private fun getSavedLanguageTag(context: Context): String {
        val stored = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LANGUAGE_TAG, SYSTEM_TAG)
            ?: SYSTEM_TAG
        return normalizeTag(stored)
    }

    private fun normalizeTag(languageTag: String): String {
        val trimmed = languageTag.trim()
        if (trimmed.isEmpty() || trimmed.equals(SYSTEM_TAG, ignoreCase = true)) {
            return SYSTEM_TAG
        }
        val primary = trimmed.lowercase(Locale.ROOT)
            .substringBefore('-')
            .substringBefore('_')
        return when (primary) {
            "iw" -> "he"
            "en", "de", "ar", "he" -> primary
            else -> SYSTEM_TAG
        }
    }
}
