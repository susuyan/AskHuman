package com.naituw.humaninloop.app

import android.app.Application
import android.app.LocaleManager
import android.content.Context
import android.os.LocaleList
import com.naituw.humaninloop.app.locale.AppLocaleController
import com.naituw.humaninloop.app.locale.AppLocaleOption
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE)
class LocaleRoutingTest {
    @Test
    @Config(sdk = [26, 32])
    fun notificationContextFollowsTheSamePreferenceAsTheActivity() {
        val base = RuntimeEnvironment.getApplication()
        val preferences = base.getSharedPreferences(AppContainer.UI_PREFS_NAME, Context.MODE_PRIVATE)
        for (option in AppLocaleOption.entries) {
            preferences.edit().putString(AppContainer.KEY_LANGUAGE, option.prefValue).apply()
            val activity = AppLocaleController.wrapContext(base, option)
            val notifications = AppLocaleController.localized(base)
            assertEquals(activity.resources.configuration.locales, notifications.resources.configuration.locales)
            option.languageTag?.let {
                assertEquals(it, notifications.resources.configuration.locales[0].toLanguageTag())
            }
        }
    }

    @Test
    @Config(sdk = [33, 34])
    fun systemLanguageTakesPrecedenceOverAStalePreference() {
        val base = RuntimeEnvironment.getApplication()
        val manager = base.getSystemService(LocaleManager::class.java)
        manager.applicationLocales = LocaleList.forLanguageTags("zh-CN")
        assertEquals(AppLocaleOption.SIMPLIFIED_CHINESE, AppLocaleController.currentOption(base, "en"))
        manager.applicationLocales = LocaleList.getEmptyLocaleList()
        assertEquals(AppLocaleOption.SYSTEM, AppLocaleController.currentOption(base, "en"))
    }
}
