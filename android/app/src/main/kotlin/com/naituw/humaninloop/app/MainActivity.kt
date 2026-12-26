package com.naituw.humaninloop.app

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import com.naituw.humaninloop.app.locale.AppLocaleController
import com.naituw.humaninloop.app.notifications.DeepLinkTarget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * SingleTop root Activity (`FragmentActivity` for `BiometricPrompt` compatibility):
 * - Applies per-app locale wrapping on API 26-32 via [AppLocaleController]
 * - Locks phones (`smallestScreenWidthDp < 600`) to portrait while letting tablets and
 *   `WideBlockViewerDialog` unlock landscape dynamically
 * - Routes incoming [DeepLinkTarget]s (notification taps & `askhuman://todo/<id>`) and
 *   [LaunchOverrides] intent extras (`scenario`, `tab`, `theme`, `lang`, `dev_overlay`)
 */
class MainActivity : FragmentActivity() {
    private val _pendingDeepLink = MutableStateFlow<DeepLinkTarget?>(null)
    val pendingDeepLink: StateFlow<DeepLinkTarget?> = _pendingDeepLink.asStateFlow()

    private val _launchOverrides = MutableStateFlow(LaunchOverrides())
    val launchOverrides: StateFlow<LaunchOverrides> = _launchOverrides.asStateFlow()

    private val container: AppContainer
        get() = (application as AskHumanApplication).container

    override fun attachBaseContext(newBase: Context) {
        val option = AppContainer.readStoredLocaleSync(newBase)
        super.attachBaseContext(AppLocaleController.wrapContext(newBase, option))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyDefaultOrientationPolicy()
        container.initialize()
        handleIncomingIntent(intent)
        enableEdgeToEdge()

        setContent {
            AskHumanApp(
                container = container,
                pendingDeepLinkFlow = pendingDeepLink,
                onConsumeDeepLink = ::consumePendingDeepLink,
                launchOverridesFlow = launchOverrides,
                onRecreateForLocale = {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                        recreate()
                    }
                },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        container.refreshNotificationPermission()
    }

    override fun onPause() {
        super.onPause()
        container.onActivityPaused()
    }

    fun consumePendingDeepLink() {
        _pendingDeepLink.value = null
    }

    private fun applyDefaultOrientationPolicy() {
        val isCompactPhone = resources.configuration.smallestScreenWidthDp < 600
        requestedOrientation = if (isCompactPhone) {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val overrides = LaunchOverrides.fromIntent(intent)
        if (overrides.hasAny) {
            overrides.language?.let { lang ->
                AppLocaleController.apply(this, lang)
            }
            overrides.scenario?.let { scenario ->
                container.enterDemoMode(scenario)
            }
            _launchOverrides.value = overrides
        }
        DeepLinkTarget.fromIntent(intent)?.let { target ->
            _pendingDeepLink.value = target
        }
    }
}
