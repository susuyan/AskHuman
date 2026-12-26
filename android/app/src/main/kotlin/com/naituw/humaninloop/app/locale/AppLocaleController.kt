package com.naituw.humaninloop.app.locale

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import com.naituw.humaninloop.app.AppContainer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/** Supported app language overrides matching `res/xml/locales_config.xml`. */
enum class AppLocaleOption(
    val prefValue: String,
    val languageTag: String?,
) {
    SYSTEM("system", null),
    ENGLISH("en", "en"),
    SIMPLIFIED_CHINESE("zh-CN", "zh-CN"),
    ;

    companion object {
        fun fromPreference(pref: String?): AppLocaleOption {
            val normalized = pref?.trim()?.lowercase(Locale.ROOT) ?: return SYSTEM
            return when {
                normalized == "en" || normalized.startsWith("en-") -> ENGLISH
                normalized == "zh" || normalized.startsWith("zh-") -> SIMPLIFIED_CHINESE
                else -> SYSTEM
            }
        }
    }
}

/**
 * Switches per-app language cleanly across API 26–36:
 * - API 33+: delegates to platform [LocaleManager.setApplicationLocales].
 * - API 26–32: updates default [Locale] and wraps Activity base [Context] via [wrapContext].
 */
object AppLocaleController {
    private val languageTags = MutableStateFlow("")
    val notificationLanguage = languageTags.asStateFlow()

    fun localized(base: Context): Context =
        wrapContext(base, AppContainer.readStoredLocaleSync(base))

    fun refresh(base: Context) {
        languageTags.value = localized(base).resources.configuration.locales.toLanguageTags()
    }

    /** Applies [option] to the running application. On API 26–32, callers should recreate the Activity. */
    fun apply(context: Context, option: AppLocaleOption) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val localeManager = context.getSystemService(LocaleManager::class.java)
            if (localeManager != null) {
                val locales = option.languageTag?.let { LocaleList.forLanguageTags(it) }
                    ?: LocaleList.getEmptyLocaleList()
                localeManager.applicationLocales = locales
                return
            }
        }
        val locale = option.languageTag?.let { Locale.forLanguageTag(it) } ?: context.resources.configuration.locales[0]
        Locale.setDefault(locale)
    }

    /** Reads the active per-app locale preference on API 33+, falling back to [storedPref] on older APIs. */
    fun currentOption(context: Context, storedPref: String? = null): AppLocaleOption {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val localeManager = context.getSystemService(LocaleManager::class.java)
            val appLocales = localeManager?.applicationLocales
            if (appLocales != null && !appLocales.isEmpty) {
                return AppLocaleOption.fromPreference(appLocales[0].toLanguageTag())
            }
            if (appLocales != null && appLocales.isEmpty) {
                return AppLocaleOption.SYSTEM
            }
        }
        return AppLocaleOption.fromPreference(storedPref)
    }

    /** Wraps [base] with a localized [Configuration] for API 26–32 `Activity.attachBaseContext`. */
    fun wrapContext(base: Context, option: AppLocaleOption): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU || option == AppLocaleOption.SYSTEM) {
            return base
        }
        val tag = option.languageTag ?: return base
        val locale = Locale.forLanguageTag(tag)
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(locale))
        return base.createConfigurationContext(config)
    }
}
