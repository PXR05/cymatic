package com.pxr.cymatic.ui.screens.settings.usb

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pxr.cymatic.R
import com.pxr.cymatic.audio.usb.UsbPlaybackState
import com.pxr.cymatic.audio.usb.dsdSettingsKey
import com.pxr.cymatic.data.store.DsdUsbMode
import com.pxr.cymatic.data.store.UsbPlaybackSettings
import com.pxr.cymatic.ui.components.common.ChoiceOption
import com.pxr.cymatic.ui.components.common.ReadingScreen
import com.pxr.cymatic.ui.components.common.WheelChoicePicker
import com.pxr.cymatic.ui.components.list.MenuItem
import com.pxr.cymatic.ui.components.list.MenuList
import com.pxr.cymatic.ui.components.pixelIcon
import com.pxr.cymatic.ui.components.screen.BaseScreen
import com.pxr.cymatic.ui.locals.LocalMediaController
import com.pxr.cymatic.ui.locals.LocalNavController
import com.pxr.cymatic.ui.navigation.Screen
import com.pxr.cymatic.ui.screens.settings.playback.BackgroundPlaybackGuide
import kotlinx.coroutines.launch

@Composable
internal fun UsbSettingsScreen(
    modifier: Modifier = Modifier,
    model: UsbAudioDiagnosticsViewModel = viewModel(),
    deviceName: String? = null,
    backgroundHelp: Boolean = false,
) {
    val state by model.state.collectAsState()
    val enabled by
    UsbPlaybackSettings.enabledFlow.collectAsState(initial = UsbPlaybackSettings.enabled)
    val active by UsbPlaybackState.active.collectAsState()
    val playbackStatus by UsbPlaybackState.status.collectAsState()
    val sessions by UsbPlaybackState.sessionReports.collectAsState()
    val dsdModes by UsbPlaybackSettings.dsdModesFlow.collectAsState(initial = emptyMap())
    val nav = LocalNavController.current
    val controller = LocalMediaController.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var batteryExempt by remember {
        mutableStateOf(BackgroundPlaybackGuide.isExempt(context))
    }
    DisposableEffect(lifecycleOwner) {
        batteryExempt = BackgroundPlaybackGuide.isExempt(context)
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                batteryExempt = BackgroundPlaybackGuide.isExempt(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var dsdDevice by remember { mutableStateOf<Pair<String, String>?>(null) }
    val export =
        rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/json")
        ) {
            model.finishExport(it)
        }
    val report = state.report
    val canOperate = !state.inspecting && !state.probing && state.permissionDeviceId == null
    val playbackLabel =
        when {
            !enabled -> "Off · normal playback"
            active -> "On · DAC output"
            report?.devices?.isEmpty() == true -> "On · connect a DAC"
            report?.devices?.any { !it.permission } == true -> "On · allow USB access"
            playbackStatus.startsWith("Normal playback") || playbackStatus.startsWith("Stopped") ->
                "On · Android fallback"

            else -> "On · ready"
        }
    if (deviceName == null && !backgroundHelp) {
        BaseScreen("USB audio", { nav.popBackStack() }, modifier = modifier) {
            MenuList(
                buildList {
                    add(
                        MenuItem.Toggle(
                            label = "Direct USB",
                            subLabel = playbackLabel,
                            icon = pixelIcon(R.drawable.ic_pixel_usb),
                            enabled = !state.probing,
                            checked = enabled,
                        ) { checked ->
                            scope.launch { UsbPlaybackSettings.setEnabled(checked) }
                        }
                    )
                    add(
                        MenuItem.Nav(
                            label = "Background playback",
                            subLabel =
                                if (batteryExempt) "Unrestricted · keeps playing when hidden"
                                else "Battery optimized · may stop when hidden",
                            icon = pixelIcon(R.drawable.ic_pixel_battery),
                            key = "background-playback",
                        ) {
                            BackgroundPlaybackGuide.openBatterySettings(context)
                        }
                    )
                    add(
                        MenuItem.Nav(
                            label = "Device steps",
                            subLabel = "${BackgroundPlaybackGuide.manufacturerLabel()} · keep Cymatic alive",
                            icon = pixelIcon(R.drawable.ic_pixel_device),
                            key = "background-steps",
                        ) {
                            nav.navigate(Screen.BackgroundPlaybackHelp.route)
                        }
                    )
                    if (report?.devices.isNullOrEmpty()) {
                        add(
                            MenuItem.Action(
                                label = "DAC",
                                subLabel = if (state.inspecting) "Searching" else "Not connected",
                                icon = pixelIcon(R.drawable.ic_pixel_diamond),
                                enabled = false,
                            )
                        )
                    }
                    report?.devices?.forEach { device ->
                        add(
                            if (device.permission) {
                                MenuItem.Nav(
                                    label = device.label,
                                    subLabel = "Connected · ${device.protocolLabel()}",
                                    icon = pixelIcon(R.drawable.ic_pixel_diamond),
                                    key = device.device.deviceName,
                                    enabled = canOperate,
                                ) {
                                    nav.navigate(
                                        Screen.UsbDeviceReport.createRoute(device.device.deviceName)
                                    )
                                }
                            } else {
                                MenuItem.Action(
                                    label = device.label,
                                    subLabel =
                                        if (state.permissionDeviceId == device.device.deviceId)
                                            "Waiting for access"
                                        else "Allow USB access",
                                    icon = pixelIcon(R.drawable.ic_pixel_diamond),
                                    key = device.device.deviceName,
                                    enabled = canOperate,
                                ) {
                                    model.inspectDevice(device.device)
                                }
                            }
                        )
                        if (device.permission) {
                            val deviceKey = device.device.dsdSettingsKey()
                            val mode =
                                DsdUsbMode.entries.firstOrNull {
                                    it.name == dsdModes["USB_DSD_MODE_$deviceKey"]
                                } ?: DsdUsbMode.AUTO
                            add(
                                MenuItem.Choice(
                                    label = "DSD output",
                                    subLabel = mode.label,
                                    icon = pixelIcon(R.drawable.ic_pixel_wave),
                                    key = "dsd-${device.device.deviceName}",
                                    enabled = canOperate,
                                ) {
                                    dsdDevice = deviceKey to device.label
                                }
                            )
                            val checks =
                                state.probeReports
                                    .filter {
                                        it.optInt("vendorId") == device.device.vendorId &&
                                            it.optInt("productId") == device.device.productId
                                    }
                                    .takeLast(2)
                            val checkLabel =
                                when {
                                    state.probing -> state.message ?: "Checking"
                                    checks.any { !it.optBoolean("streamingCompleted") } ->
                                        "Failed · open DAC details"

                                    checks.size == 2 -> "Passed · 44.1 + 48 kHz"
                                    else -> "Pauses playback · 4 s silence"
                                }
                            add(
                                MenuItem.Action(
                                    label = "Check DAC",
                                    subLabel = checkLabel,
                                    icon = pixelIcon(R.drawable.ic_pixel_check),
                                    key = "check-${device.device.deviceName}",
                                    enabled = canOperate && (controller != null || !active),
                                ) {
                                    controller?.pause()
                                    controller?.stop()
                                    model.runChecks(device.device)
                                }
                            )
                        }
                    }
                    if (state.probing) {
                        add(
                            MenuItem.Action(
                                label = "Cancel",
                                subLabel = "Stop check",
                                icon = pixelIcon(R.drawable.ic_pixel_close),
                                onClick = model::cancelProbe,
                            )
                        )
                    }
                    add(
                        MenuItem.Action(
                            label = "Refresh",
                            subLabel = if (state.inspecting) "Updating" else "Update connected DACs",
                            icon = pixelIcon(R.drawable.ic_pixel_refresh),
                            enabled = canOperate,
                            onClick = model::refresh,
                        )
                    )
                    add(
                        MenuItem.Action(
                            label = "Export",
                            subLabel = if (state.exporting) "Saving" else "Save full report",
                            icon = pixelIcon(R.drawable.ic_pixel_upload),
                            enabled = report != null && canOperate && !state.exporting,
                        ) {
                            if (model.prepareExport()) export.launch("cymatic-usb-diagnostics.json")
                        }
                    )
                }
            )
        }
    }
    dsdDevice?.let { (deviceKey, _) ->
        val selected =
            DsdUsbMode.entries.firstOrNull {
                it.name == dsdModes["USB_DSD_MODE_$deviceKey"]
            } ?: DsdUsbMode.AUTO
        WheelChoicePicker(
            title = "DSD output",
            options =
                DsdUsbMode.entries.map { mode ->
                    ChoiceOption(
                        value = mode,
                        label = mode.label,
                        helper =
                            when (mode) {
                                DsdUsbMode.AUTO -> "PCM unless the DAC is verified"
                                DsdUsbMode.PCM -> "Works with PCM-only DACs"
                                DsdUsbMode.DOP -> "Use with a DoP-capable DAC"
                            },
                    )
                },
            selected = selected,
            onSelect = { mode ->
                scope.launch { UsbPlaybackSettings.setDsdMode(deviceKey, mode) }
            },
            onDismiss = { dsdDevice = null },
        )
    }
    if (deviceName != null || backgroundHelp) {
        val device = report?.devices?.firstOrNull { it.device.deviceName == deviceName }
        val title =
            if (backgroundHelp)
                "Background playback · ${BackgroundPlaybackGuide.manufacturerLabel()}"
            else device?.label ?: "DAC details"
        ReadingScreen(title, { nav.popBackStack() }) {
            Text(
                if (backgroundHelp) BackgroundPlaybackGuide.stepsText()
                else
                    device?.let { usbSettingsReport(it, state, playbackStatus, sessions) }
                        ?: "DAC disconnected",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
    }
}
