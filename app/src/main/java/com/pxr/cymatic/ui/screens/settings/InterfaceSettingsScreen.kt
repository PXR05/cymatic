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
import com.pxr.cymatic.ui.components.common.ChoiceOption
import com.pxr.cymatic.ui.components.common.WheelChoicePicker
import com.pxr.cymatic.ui.components.common.WheelNumberEditor
import com.pxr.cymatic.ui.components.list.MenuItem
import com.pxr.cymatic.ui.components.list.MenuList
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
            MenuList(
                listOf(
                    MenuItem.Value(
                        label = "Wheel size",
                        subLabel = percent(settings.wheelSizePercent),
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
                    MenuItem.Value(
                        label = "Wheel sensitivity",
                        subLabel = percent(sensitivity * 100),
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
                    MenuItem.Toggle(
                        label = "Haptic feedback",
                        icon = pixelIcon(R.drawable.ic_pixel_vibrate),
                        checked = settings.hapticsEnabled,
                    ) { enabled ->
                        scope.launch {
                            SettingsStore.setWheelHapticsEnabled(enabled)
                        }
                    },
                    MenuItem.Value(
                        label = "Gesture pause",
                        subLabel = milliseconds(settings.gesturePauseMs.toFloat()),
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
                    MenuItem.Value(
                        label = "Screen padding",
                        subLabel = densityPixels(settings.screenPaddingDp),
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
                    MenuItem.Toggle(
                        label = "Cover art default",
                        icon = pixelIcon(R.drawable.ic_pixel_image),
                        checked = settings.coverVisibleByDefault,
                    ) { visible ->
                        scope.launch {
                            SettingsStore.setCoverVisibleByDefault(visible)
                        }
                    },
                    MenuItem.Toggle(
                        label = "Show icons",
                        icon = pixelIcon(R.drawable.ic_pixel_diamond),
                        checked = settings.showIcons,
                    ) { show ->
                        scope.launch { SettingsStore.setShowIcons(show) }
                    },
                    MenuItem.Nav(
                        label = "Text scrolling",
                        subLabel = "${percent(settings.textScrollSpeed / 24 * 100)} · ${seconds(settings.textScrollDelayMs.toFloat())}",
                        icon = pixelIcon(R.drawable.ic_pixel_text),
                    ) {
                        nav.navigate(Screen.TextScrollingSettings.route)
                    },
                    MenuItem.Choice(
                        label = "Preferred CJK font",
                        subLabel = settings.preferredCjkFont?.label ?: "Device language",
                        icon = pixelIcon(R.drawable.ic_pixel_text),
                    ) {
                        showCjkFonts = true
                    },
                    MenuItem.Choice(
                        label = "Keep screen awake",
                        subLabel = settings.screenAwakeMode.label,
                        icon = pixelIcon(R.drawable.ic_pixel_sun),
                    ) {
                        showScreenAwake = true
                    },
                    MenuItem.Choice(
                        label = "Standby",
                        subLabel =
                            if (settings.standbyTimeoutMs == 0L) "Off"
                            else "${settings.standbyTimeoutMs / 1000} s",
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
            MenuList(
                listOf(
                    MenuItem.Value(
                        label = "Speed",
                        subLabel = percent(settings.textScrollSpeed / 24 * 100),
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
                    MenuItem.Value(
                        label = "Start delay",
                        subLabel = seconds(settings.textScrollDelayMs.toFloat()),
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
        WheelChoicePicker(
            title = "Preferred CJK font",
            options =
                (listOf(null) + CjkFontVariant.entries).map { variant ->
                    ChoiceOption(variant, variant?.label ?: "Device language")
                },
            selected = settings.preferredCjkFont,
            onSelect = { variant ->
                scope.launch { SettingsStore.setPreferredCjkFont(variant) }
            },
            onDismiss = { showCjkFonts = false },
        )
    }

    if (showScreenAwake) {
        WheelChoicePicker(
            title = "Keep screen awake",
            options =
                ScreenAwakeMode.entries.map { mode ->
                    ChoiceOption(mode, mode.label)
                },
            selected = settings.screenAwakeMode,
            onSelect = { mode ->
                scope.launch { SettingsStore.setScreenAwakeMode(mode) }
            },
            onDismiss = { showScreenAwake = false },
        )
    }

    if (showStandby) {
        WheelChoicePicker(
            title = "Standby · touch to wake",
            options =
                listOf(0L, 15_000L, 30_000L, 60_000L, 120_000L, 300_000L).map { timeout ->
                    ChoiceOption(
                        timeout,
                        if (timeout == 0L) "Off" else "After ${timeout / 1000} s",
                    )
                },
            selected = settings.standbyTimeoutMs,
            onSelect = { timeout ->
                scope.launch { SettingsStore.setStandbyTimeoutMs(timeout) }
            },
            onDismiss = { showStandby = false },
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
