package com.pxr.cymatic.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.pxr.cymatic.R
import com.pxr.cymatic.data.model.CjkFontVariant
import com.pxr.cymatic.data.store.ScreenAwakeMode
import com.pxr.cymatic.data.store.SettingsStore
import com.pxr.cymatic.data.store.setCoverVisibleByDefault
import com.pxr.cymatic.data.store.setGesturePauseMs
import com.pxr.cymatic.data.store.setPreferredCjkFont
import com.pxr.cymatic.data.store.setScreenAwakeMode
import com.pxr.cymatic.data.store.setScreenPaddingDp
import com.pxr.cymatic.data.store.setShowIcons
import com.pxr.cymatic.data.store.setStandbyTimeoutMs
import com.pxr.cymatic.data.store.setTextScrollDelayMs
import com.pxr.cymatic.data.store.setTextScrollSpeed
import com.pxr.cymatic.data.store.setWheelHapticsEnabled
import com.pxr.cymatic.data.store.setWheelSizePercent
import com.pxr.cymatic.ui.components.common.WheelContextMenu
import com.pxr.cymatic.ui.components.common.WheelNumberEditor
import com.pxr.cymatic.ui.components.list.NavigationItem
import com.pxr.cymatic.ui.components.list.NavigationList
import com.pxr.cymatic.ui.components.pixelIcon
import com.pxr.cymatic.ui.components.screen.BaseScreen
import com.pxr.cymatic.ui.locals.LocalInterfaceSettings
import com.pxr.cymatic.ui.locals.LocalNavController
import com.pxr.cymatic.ui.navigation.Screen
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private data class InterfaceNumberEdit(
    val title: String,
    val value: Float,
    val range: ClosedFloatingPointRange<Float>,
    val step: Float,
    val format: (Float) -> String,
    val inputToValue: (Float) -> Float = { it },
    val save: suspend (Float) -> Unit,
)

private fun percent(value: Float) = "${value.roundToInt()}%"

private fun milliseconds(value: Float) = "${value.roundToInt()} ms"

private fun densityPixels(value: Float) = "${value.roundToInt()} dp"

private fun seconds(value: Float) = String.format(Locale.US, "%.1f s", value / 1000)

@Composable
internal fun InterfaceSettingsScreen(pageRoute: String = Screen.InterfaceSettings.route) {
    val nav = LocalNavController.current
    val scope = rememberCoroutineScope()
    val settings = LocalInterfaceSettings.current
    val sensitivity by
    SettingsStore.wheelSensitivityFlow.collectAsState(
        initial = SettingsStore.currentWheelSensitivity
    )
    var number by remember { mutableStateOf<InterfaceNumberEdit?>(null) }
    var showScreenAwake by remember { mutableStateOf(false) }
    var showStandby by remember { mutableStateOf(false) }
    var showCjkFonts by remember { mutableStateOf(false) }

    if (pageRoute == Screen.InterfaceSettings.route) {
        BaseScreen(title = "Interface", onBackClick = { nav.popBackStack() }) {
            NavigationList(
                listOf(
                    NavigationItem(
                        "Wheel size",
                        percent(settings.wheelSizePercent),
                        icon = pixelIcon(R.drawable.ic_pixel_wheel),
                    ) {
                        number =
                            InterfaceNumberEdit(
                                "Wheel size",
                                settings.wheelSizePercent,
                                60f..120f,
                                5f,
                                ::percent,
                            ) {
                                SettingsStore.setWheelSizePercent(it)
                            }
                    },
                    NavigationItem(
                        "Wheel sensitivity",
                        percent(sensitivity * 100),
                        icon = pixelIcon(R.drawable.ic_pixel_sliders),
                    ) {
                        number =
                            InterfaceNumberEdit(
                                "Wheel sensitivity",
                                sensitivity * 100,
                                25f..300f,
                                5f,
                                ::percent,
                            ) {
                                SettingsStore.setWheelSensitivity(it / 100)
                            }
                    },
                    NavigationItem(
                        "Haptic feedback",
                        if (settings.hapticsEnabled) "On" else "Off",
                        icon = pixelIcon(R.drawable.ic_pixel_vibrate),
                        checked = settings.hapticsEnabled,
                    ) {
                        scope.launch {
                            SettingsStore.setWheelHapticsEnabled(!settings.hapticsEnabled)
                        }
                    },
                    NavigationItem(
                        "Gesture pause",
                        milliseconds(settings.gesturePauseMs.toFloat()),
                        icon = pixelIcon(R.drawable.ic_pixel_clock),
                    ) {
                        number =
                            InterfaceNumberEdit(
                                "Gesture pause",
                                settings.gesturePauseMs.toFloat(),
                                100f..1000f,
                                20f,
                                ::milliseconds,
                            ) {
                                SettingsStore.setGesturePauseMs(it.roundToLong())
                            }
                    },
                    NavigationItem(
                        "Screen padding",
                        densityPixels(settings.screenPaddingDp),
                        icon = pixelIcon(R.drawable.ic_pixel_interface),
                    ) {
                        number =
                            InterfaceNumberEdit(
                                "Screen padding",
                                settings.screenPaddingDp,
                                0f..48f,
                                2f,
                                ::densityPixels,
                            ) {
                                SettingsStore.setScreenPaddingDp(it)
                            }
                    },
                    NavigationItem(
                        "Cover art default",
                        if (settings.coverVisibleByDefault) "Shown" else "Hidden",
                        icon = pixelIcon(R.drawable.ic_pixel_image),
                        checked = settings.coverVisibleByDefault,
                    ) {
                        scope.launch {
                            SettingsStore.setCoverVisibleByDefault(!settings.coverVisibleByDefault)
                        }
                    },
                    NavigationItem(
                        "Show icons",
                        if (settings.showIcons) "On" else "Off",
                        icon = pixelIcon(R.drawable.ic_pixel_diamond),
                        checked = settings.showIcons,
                    ) {
                        scope.launch { SettingsStore.setShowIcons(!settings.showIcons) }
                    },
                    NavigationItem(
                        "Text scrolling",
                        "${percent(settings.textScrollSpeed / 24 * 100)} · ${seconds(settings.textScrollDelayMs.toFloat())}",
                        icon = pixelIcon(R.drawable.ic_pixel_text),
                    ) {
                        nav.navigate(Screen.TextScrollingSettings.route)
                    },
                    NavigationItem(
                        "Preferred CJK font",
                        settings.preferredCjkFont?.label ?: "Device language",
                        icon = pixelIcon(R.drawable.ic_pixel_text),
                    ) {
                        showCjkFonts = true
                    },
                    NavigationItem(
                        "Keep screen awake",
                        settings.screenAwakeMode.label,
                        icon = pixelIcon(R.drawable.ic_pixel_sun),
                    ) {
                        showScreenAwake = true
                    },
                    NavigationItem(
                        "Standby",
                        if (settings.standbyTimeoutMs == 0L) "Off"
                        else "After ${settings.standbyTimeoutMs / 1000} s",
                        icon = pixelIcon(R.drawable.ic_pixel_moon),
                    ) {
                        showStandby = true
                    },
                )
            )
        }
    }
    if (pageRoute == Screen.TextScrollingSettings.route) {
        BaseScreen("Text scrolling", { nav.popBackStack() }) {
            NavigationList(
                listOf(
                    NavigationItem(
                        "Speed",
                        percent(settings.textScrollSpeed / 24 * 100),
                        icon = pixelIcon(R.drawable.ic_pixel_speed),
                    ) {
                        number =
                            InterfaceNumberEdit(
                                "Scroll speed",
                                settings.textScrollSpeed / 24 * 100,
                                50f..400f,
                                25f,
                                ::percent,
                            ) {
                                SettingsStore.setTextScrollSpeed(24 * it / 100)
                            }
                    },
                    NavigationItem(
                        "Start delay",
                        seconds(settings.textScrollDelayMs.toFloat()),
                        icon = pixelIcon(R.drawable.ic_pixel_clock),
                    ) {
                        number =
                            InterfaceNumberEdit(
                                "Start delay",
                                settings.textScrollDelayMs.toFloat(),
                                0f..5000f,
                                100f,
                                ::seconds,
                                inputToValue = { it * 1000 },
                            ) {
                                SettingsStore.setTextScrollDelayMs(it.roundToLong())
                            }
                    },
                )
            )
        }
    }

    if (showCjkFonts) {
        WheelContextMenu(
            "Preferred CJK font",
            (listOf(null) + CjkFontVariant.entries).map { variant ->
                NavigationItem(
                    variant?.label ?: "Device language",
                    checked = variant == settings.preferredCjkFont,
                ) {
                    scope.launch { SettingsStore.setPreferredCjkFont(variant) }
                    showCjkFonts = false
                }
            },
            { showCjkFonts = false },
        )
    }

    if (showScreenAwake) {
        WheelContextMenu(
            "Keep screen awake",
            ScreenAwakeMode.entries.map { mode ->
                NavigationItem(
                    mode.label,
                    if (mode == settings.screenAwakeMode) "Selected" else null,
                    checked = mode == settings.screenAwakeMode,
                ) {
                    scope.launch { SettingsStore.setScreenAwakeMode(mode) }
                    showScreenAwake = false
                }
            },
            { showScreenAwake = false },
        )
    }

    if (showStandby) {
        WheelContextMenu(
            "Standby · touch to wake",
            listOf(0L, 15_000L, 30_000L, 60_000L, 120_000L, 300_000L).map { timeout ->
                NavigationItem(
                    if (timeout == 0L) "Off" else "After ${timeout / 1000} s",
                    if (timeout == settings.standbyTimeoutMs) "Selected" else null,
                    checked = timeout == settings.standbyTimeoutMs,
                ) {
                    scope.launch { SettingsStore.setStandbyTimeoutMs(timeout) }
                    showStandby = false
                }
            },
            { showStandby = false },
        )
    }

    number?.let { edit ->
        WheelNumberEditor(
            edit.title,
            edit.value,
            edit.range,
            edit.step,
            edit.format,
            onSave = edit.save,
            inputToValue = edit.inputToValue,
            onDismiss = { number = null },
        )
    }
}
