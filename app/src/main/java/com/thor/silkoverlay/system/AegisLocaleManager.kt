package com.thor.silkoverlay.system

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

enum class AppLanguage(val id: String, val languageTag: String?) {
    SYSTEM("system", null),
    ENGLISH("en", "en"),
    FRENCH("fr", "fr");

    companion object {
        fun fromId(id: String?): AppLanguage =
            entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}

object AegisLocaleManager {
    private const val PREFS_NAME = "silk_overlay_prefs"
    private const val KEY_APP_LANGUAGE = "app_language"

    fun readSavedLanguage(context: Context): AppLanguage {
        return try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            AppLanguage.fromId(prefs.getString(KEY_APP_LANGUAGE, null))
        } catch (_: Throwable) {
            AppLanguage.SYSTEM
        }
    }

    fun applyAppLanguage(context: Context, language: AppLanguage) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                val lm = context.getSystemService(LocaleManager::class.java)
                lm?.applicationLocales = if (language.languageTag == null) {
                    LocaleList.getEmptyLocaleList()
                } else {
                    LocaleList.forLanguageTags(language.languageTag)
                }
            } catch (_: Throwable) {
            }
        }
    }

    fun wrapContext(context: Context, language: AppLanguage = readSavedLanguage(context)): Context {
        val tag = language.languageTag ?: return context
        val targetLocale = Locale.forLanguageTag(tag)
        val config = Configuration(context.resources.configuration)
        config.setLocale(targetLocale)
        config.setLayoutDirection(targetLocale)
        return try {
            context.createConfigurationContext(config)
        } catch (_: Throwable) {
            context
        }
    }

    fun localizedResourcesContext(
        context: Context,
        language: AppLanguage = readSavedLanguage(context)
    ): Context {
        if (language != AppLanguage.SYSTEM) {
            return wrapContext(context, language)
        }
        return context
    }

    fun isFrench(context: Context): Boolean {
        val lang = readSavedLanguage(context)
        if (lang == AppLanguage.FRENCH) return true
        if (lang == AppLanguage.ENGLISH) return false
        val effectiveLocale = try {
            context.resources.configuration.locales.get(0)
        } catch (_: Throwable) {
            Locale.getDefault()
        }
        return effectiveLocale?.language == Locale.FRENCH.language
    }
}
