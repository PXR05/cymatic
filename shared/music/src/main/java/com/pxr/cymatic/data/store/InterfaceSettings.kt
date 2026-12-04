package com.pxr.cymatic.data.store

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.pxr.cymatic.data.model.CjkFontVariant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ScreenAwakeMode(val label: String) {
    NEVER("Never"),
    DURING_PLAYBACK("During playback"),
    ALWAYS("Always"),
}

data class InterfaceSettings(
    val gesturePauseMs: Long = 220L,
    val hapticsEnabled: Boolean = true,
    val wheelSizePercent: Float = 100f,
    val textScrollSpeed: Float = 24f,
    val textScrollDelayMs: Long = 2200L,
    val coverVisibleByDefault: Boolean = true,
    val screenAwakeMode: ScreenAwakeMode = ScreenAwakeMode.NEVER,
    val standbyTimeoutMs: Long = 0L,
    val screenPaddingDp: Float = 18f,
    val showIcons: Boolean = false,
    val preferredCjkFont: CjkFontVariant? = null,
)

private val GesturePauseKey = longPreferencesKey("WHEEL_GESTURE_PAUSE_MS")
private val HapticsKey = booleanPreferencesKey("WHEEL_HAPTICS_ENABLED")
private val WheelSizeKey = floatPreferencesKey("WHEEL_SIZE_PERCENT")
private val TextSpeedKey = floatPreferencesKey("INTERFACE_TEXT_SCROLL_SPEED")
private val TextDelayKey = longPreferencesKey("INTERFACE_TEXT_SCROLL_DELAY_MS")
private val CoverDefaultKey = booleanPreferencesKey("WHEEL_COVER_VISIBLE_DEFAULT")
private val ScreenAwakeKey = stringPreferencesKey("INTERFACE_SCREEN_AWAKE_MODE")
private val StandbyTimeoutKey = longPreferencesKey("INTERFACE_STANDBY_TIMEOUT_MS")
private val ScreenPaddingKey = floatPreferencesKey("WHEEL_SCREEN_PADDING_DP")
private val ShowIconsKey = booleanPreferencesKey("INTERFACE_SHOW_ICONS")
private val PreferredCjkFontKey = stringPreferencesKey("INTERFACE_PREFERRED_CJK_FONT")

private fun readInterfaceSettings(prefs: Preferences?): InterfaceSettings {
    val defaults = InterfaceSettings()
    return InterfaceSettings(
        gesturePauseMs =
            (prefs?.get(GesturePauseKey) ?: defaults.gesturePauseMs).coerceIn(100L, 1000L),
        hapticsEnabled = prefs?.get(HapticsKey) ?: defaults.hapticsEnabled,
        wheelSizePercent =
            (prefs?.get(WheelSizeKey) ?: defaults.wheelSizePercent).coerceIn(60f, 120f),
        textScrollSpeed = (prefs?.get(TextSpeedKey) ?: defaults.textScrollSpeed).coerceIn(8f, 96f),
        textScrollDelayMs =
            (prefs?.get(TextDelayKey) ?: defaults.textScrollDelayMs).coerceIn(0L, 5000L),
        coverVisibleByDefault = prefs?.get(CoverDefaultKey) ?: defaults.coverVisibleByDefault,
        screenAwakeMode =
            ScreenAwakeMode.entries.firstOrNull { it.name == prefs?.get(ScreenAwakeKey) }
                ?: defaults.screenAwakeMode,
        standbyTimeoutMs =
            (prefs?.get(StandbyTimeoutKey) ?: 0L).let {
                if (it == 0L) 0L else it.coerceIn(10_000L, 600_000L)
            },
        screenPaddingDp =
            (prefs?.get(ScreenPaddingKey) ?: defaults.screenPaddingDp).coerceIn(0f, 48f),
        showIcons = prefs?.get(ShowIconsKey) ?: defaults.showIcons,
        preferredCjkFont = CjkFontVariant.fromPreference(prefs?.get(PreferredCjkFontKey)),
    )
}

val SettingsStore.interfaceSettingsFlow: Flow<InterfaceSettings>
    get() = store.data.map(::readInterfaceSettings)

val SettingsStore.currentInterfaceSettings: InterfaceSettings
    get() = readInterfaceSettings(currentPreferences)

suspend fun SettingsStore.setGesturePauseMs(value: Long) {
    store.edit { it[GesturePauseKey] = value.coerceIn(100L, 1000L) }
}

suspend fun SettingsStore.setWheelHapticsEnabled(value: Boolean) {
    store.edit { it[HapticsKey] = value }
}

suspend fun SettingsStore.setWheelSizePercent(value: Float) {
    store.edit { it[WheelSizeKey] = value.coerceIn(60f, 120f) }
}

suspend fun SettingsStore.setScreenPaddingDp(value: Float) {
    store.edit { it[ScreenPaddingKey] = value.coerceIn(0f, 48f) }
}

suspend fun SettingsStore.setTextScrollSpeed(value: Float) {
    store.edit { it[TextSpeedKey] = value.coerceIn(8f, 96f) }
}

suspend fun SettingsStore.setTextScrollDelayMs(value: Long) {
    store.edit { it[TextDelayKey] = value.coerceIn(0L, 5000L) }
}

suspend fun SettingsStore.setCoverVisibleByDefault(value: Boolean) {
    store.edit { it[CoverDefaultKey] = value }
}

suspend fun SettingsStore.setShowIcons(value: Boolean) {
    store.edit { it[ShowIconsKey] = value }
}

suspend fun SettingsStore.setPreferredCjkFont(value: CjkFontVariant?) {
    store.edit { prefs ->
        if (value == null) prefs.remove(PreferredCjkFontKey)
        else prefs[PreferredCjkFontKey] = value.name
    }
}

suspend fun SettingsStore.setScreenAwakeMode(value: ScreenAwakeMode) {
    store.edit { it[ScreenAwakeKey] = value.name }
}

suspend fun SettingsStore.setStandbyTimeoutMs(value: Long) {
    store.edit {
        it[StandbyTimeoutKey] = if (value == 0L) 0L else value.coerceIn(10_000L, 600_000L)
    }
}

data class WheelPageState(
    val panel: String = "BROWSER",
    val previousPanel: String = "BROWSER",
    val browserRoute: String = "wheel_music",
    val browserRoot: String = "wheel_music",
    val backStack: List<String> = listOf("home"),
    val lyricsVisible: Boolean = false,
)

private val WheelPanelKey = stringPreferencesKey("WHEEL_LAST_PANEL")
private val WheelPreviousPanelKey = stringPreferencesKey("WHEEL_LAST_PREVIOUS_PANEL")
private val WheelBrowserRouteKey = stringPreferencesKey("WHEEL_LAST_BROWSER_ROUTE")
private val WheelBrowserRootKey = stringPreferencesKey("WHEEL_LAST_BROWSER_ROOT")
private val WheelBackStackKey = stringPreferencesKey("WHEEL_LAST_BACK_STACK")
private val WheelLyricsVisibleKey = booleanPreferencesKey("WHEEL_LYRICS_VISIBLE")

private fun readWheelPageState(prefs: Preferences?): WheelPageState? {
    val p = prefs ?: return null
    val panel = p[WheelPanelKey] ?: return null
    val previousPanel = p[WheelPreviousPanelKey] ?: "BROWSER"
    val browserRoute = p[WheelBrowserRouteKey] ?: "wheel_music"
    val browserRoot = p[WheelBrowserRootKey] ?: "wheel_music"
    val backStack =
        p[WheelBackStackKey]?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
    return WheelPageState(
        panel = panel,
        previousPanel = previousPanel,
        browserRoute = browserRoute,
        browserRoot = browserRoot,
        backStack = if (backStack.isEmpty()) listOf("home") else backStack,
        lyricsVisible = p[WheelLyricsVisibleKey]
            ?: (panel == "LYRICS" || previousPanel == "LYRICS" || "lyrics" in backStack),
    )
}

val SettingsStore.wheelPageStateFlow: Flow<WheelPageState?>
    get() = store.data.map(::readWheelPageState)

val SettingsStore.currentWheelPageState: WheelPageState?
    get() = readWheelPageState(currentPreferences)

suspend fun SettingsStore.setWheelPageState(state: WheelPageState) {
    store.edit {
        it[WheelPanelKey] = state.panel
        it[WheelPreviousPanelKey] = state.previousPanel
        it[WheelBrowserRouteKey] = state.browserRoute
        it[WheelBrowserRootKey] = state.browserRoot
        it[WheelBackStackKey] = state.backStack.joinToString("\n")
        it[WheelLyricsVisibleKey] = state.lyricsVisible
    }
}
