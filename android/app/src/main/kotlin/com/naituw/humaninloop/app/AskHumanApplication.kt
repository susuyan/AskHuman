package com.naituw.humaninloop.app

import android.app.Application

/**
 * AskHuman Android Application owning the process-wide [AppContainer].
 */
class AskHumanApplication : Application() {
    val container: AppContainer by lazy { AppContainer(applicationContext) }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        container.refreshLanguage()
    }

    override fun onCreate() {
        super.onCreate()
        container.initialize()
    }
}
