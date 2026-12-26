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
        if (lastNonConfigurationInstance == null) applyDefaultOrientationPolicy()
        container.initialize()
        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        } else {
            _launchOverrides.value = LaunchOverrides(
                tab = AppTab.fromKey(savedInstanceState.getString("launchTab")),
                theme = LaunchOverrides.parseTheme(savedInstanceState.getString("launchTheme")),
                developerOverlay = savedInstanceState.getString("launchOverlay")?.toBooleanStrictOrNull(),
            )
            LaunchOverrides.parseScenario(savedInstanceState.getString("demo"))?.let(container::enterDemoMode)
            _pendingDeepLink.value = DeepLinkTarget.fromIntent(savedInstanceState.getBundle("pending")?.let {
                Intent().putExtras(it).setData(it.getString("uri")?.let(android.net.Uri::parse))
            })
        }
        enableEdgeToEdge()

        setContent {
            AskHumanApp(
                container = container,
                pendingDeepLinkFlow = pendingDeepLink,
                onConsumeDeepLink = ::consumePendingDeepLink,
                launchOverridesFlow = launchOverrides,
                onConsumeTab = { _launchOverrides.value = launchOverrides.value.copy(tab = null) },
                onClearThemeOverride = { _launchOverrides.value = launchOverrides.value.copy(theme = null) },
                onRecreateForLocale = {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                        recreate()
                    }
                },
            )
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("launchTab", launchOverrides.value.tab?.routeKey)
        outState.putString("launchTheme", launchOverrides.value.theme?.prefValue)
        outState.putString("launchOverlay", launchOverrides.value.developerOverlay?.toString())
        outState.putString("demo", (container.activeSession.value.mode as? BackendMode.Demo)?.scenario?.name)
        val pending = pendingDeepLink.value ?: return
        val fields = Bundle()
        when (pending) {
            is DeepLinkTarget.Notification -> pending.hint.copy(
                title = null, subtitle = null, body = null,
            ).toExtrasMap().forEach { (key, value) ->
                fields.putString(key, value)
            }
            is DeepLinkTarget.Todo -> fields.putString("uri", "askhuman://todo/${pending.id}")
        }
        outState.putBundle("pending", fields)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        container.onActivityStarted()
    }

    override fun onResume() {
        super.onResume()
        container.onAppResumed(
            Build.VERSION.SDK_INT >= 33 && shouldShowRequestPermissionRationale(android.Manifest.permission.POST_NOTIFICATIONS),
        )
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
                if (AppLocaleController.currentOption(this, container.preferences.value.language) != lang) {
                    container.setLanguage(lang.toFeatureLanguageOption())
                    if (Build.VERSION.SDK_INT < 33) recreate()
                }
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
