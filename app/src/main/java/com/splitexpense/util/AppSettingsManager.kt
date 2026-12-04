package com.splitexpense.util

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Persists app-wide settings — currently just the single currency used across every
 * group. Currency is intentionally an app-level setting rather than a per-group one:
 * FairShare aggregates totals across groups (e.g. the Home screen summary banner), and
 * letting each group pick its own currency made those aggregates meaningless once more
 * than one currency was in play. One global currency keeps every total, chart and PDF
 * consistent everywhere.
 *
 * Backed by the same SharedPreferences file as [ApiKeyManager]. Held as a singleton on
 * [com.splitexpense.SplitExpenseApplication] so every ViewModel observes the same
 * [currencyCode] StateFlow instance — a change made from one screen is reflected
 * immediately on every other screen currently alive, with no DB round-trip needed.
 */
class AppSettingsManager(context: Context) {

    private val appContext = context.applicationContext

    private val prefs = context.getSharedPreferences("fairshare_prefs", Context.MODE_PRIVATE)

    private val _currencyCode =
        MutableStateFlow(prefs.getString(KEY_CURRENCY, DEFAULT_CURRENCY) ?: DEFAULT_CURRENCY)
    val currencyCode: StateFlow<String> = _currencyCode.asStateFlow()

    fun setCurrencyCode(code: String) {
        prefs.edit().putString(KEY_CURRENCY, code).apply()
        _currencyCode.value = code
    }

    /**
     * The user's own name, matched (case-insensitively) to a member in each group — that member is
     * "you" (see [com.splitexpense.data.model.findMe]). Blank = not set: no personal views.
     */
    private val _myName = MutableStateFlow(prefs.getString(KEY_MY_NAME, "") ?: "")
    val myName: StateFlow<String> = _myName.asStateFlow()

    fun setMyName(name: String) {
        val trimmed = name.trim()
        prefs.edit().putString(KEY_MY_NAME, trimmed).apply()
        _myName.value = trimmed
    }

    /** Settings › Theme: "SYSTEM" (default), "LIGHT" or "DARK" — a [com.splitexpense.ui.theme.ThemeMode] name. */
    private val _themeMode = MutableStateFlow(prefs.getString(KEY_THEME, "SYSTEM") ?: "SYSTEM")
    val themeMode: StateFlow<String> = _themeMode.asStateFlow()

    fun setThemeMode(mode: String) {
        prefs.edit().putString(KEY_THEME, mode).apply()
        _themeMode.value = mode
        applyNightMode()
    }

    /**
     * Android 12+: hands the app's Theme choice to the system (UiModeManager.setApplicationNightMode),
     * so the launch screen and `@color/window_background` already use the app's light/dark before
     * any app code runs — no light flash when the app is set to Dark on a light phone (or the other
     * way round). The system persists it; calling it again with the same value is a no-op.
     */
    fun applyNightMode() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val ui = appContext.getSystemService(UiModeManager::class.java) ?: return
        ui.setApplicationNightMode(
            when (_themeMode.value) {
                "LIGHT" -> UiModeManager.MODE_NIGHT_NO
                "DARK" -> UiModeManager.MODE_NIGHT_YES
                else -> UiModeManager.MODE_NIGHT_AUTO
            }
        )
    }

    /** Settings › Match wallpaper colours (Material You, Android 12+). Money colours stay fixed. */
    private val _dynamicColor = MutableStateFlow(prefs.getBoolean(KEY_DYNAMIC, false))
    val dynamicColor: StateFlow<Boolean> = _dynamicColor.asStateFlow()

    fun setDynamicColor(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DYNAMIC, enabled).apply()
        _dynamicColor.value = enabled
    }

    /** Settings › Appearance › Colour: an [com.splitexpense.ui.theme.AccentColor] name. */
    private val _accentColor = MutableStateFlow(prefs.getString(KEY_ACCENT, null) ?: "INDIGO")
    val accentColor: StateFlow<String> = _accentColor.asStateFlow()

    fun setAccentColor(name: String) {
        prefs.edit().putString(KEY_ACCENT, name).apply()
        _accentColor.value = name
    }

    companion object {
        private const val KEY_ACCENT = "accent_color"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_DYNAMIC = "dynamic_color"
        private const val KEY_MY_NAME = "my_name"
        private const val KEY_CURRENCY = "app_currency_code"
        private const val DEFAULT_CURRENCY = "INR"
    }
}
