package com.pxr.cymatic.ui.screens.settings.sync

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.pxr.cymatic.R
import com.pxr.cymatic.sync.AudioStreamCapabilities
import com.pxr.cymatic.sync.SyncContentMode
import com.pxr.cymatic.ui.components.common.ChoiceOption
import com.pxr.cymatic.ui.components.common.ConfirmAction
import com.pxr.cymatic.ui.components.common.WheelChoicePicker
import com.pxr.cymatic.ui.components.common.WheelConfirmSheet
import com.pxr.cymatic.ui.components.list.MenuItem
import com.pxr.cymatic.ui.components.list.MenuList
import com.pxr.cymatic.ui.components.pixelIcon

private data class QualityChoice(
    val shortLabel: String,
    val label: String,
    val transcodeOnMetered: Boolean,
    val bitrateKbps: Int,
)

private val mobileQualityChoices =
    listOf(
        QualityChoice("Original", "Original", false, 192),
        QualityChoice("128k", "128k", true, 128),
        QualityChoice("192k", "192k", true, 192),
        QualityChoice("256k", "256k", true, 256),
        QualityChoice("320k", "320k", true, 320),
    )

private fun offlineModeLabel(mode: SyncContentMode): String =
    when (mode) {
        SyncContentMode.NONE -> "None"
        SyncContentMode.SELECTED_PLAYLISTS -> "Selected playlists"
        SyncContentMode.ALL -> "All music"
    }

@Composable
internal fun RemoteSourcePage(
    state: RemoteSourceState,
    onDismiss: () -> Unit,
    onConnection: () -> Unit,
    onRefresh: () -> Unit,
    onCancelRefresh: () -> Unit,
    onMode: (SyncContentMode) -> Unit,
    onPlaylists: () -> Unit,
    onDownload: () -> Unit,
    onStreamingQuality: (Boolean, Int) -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onRemove: (deleteDownloads: Boolean) -> Unit,
) {
    var showOfflineModePicker by remember { mutableStateOf(false) }
    var showQualityPicker by remember { mutableStateOf(false) }
    var showRemoveConfirm by remember { mutableStateOf(false) }

    SyncSettingsPage(state.displayName, onDismiss) {
        MenuList(
            buildList {
                if (state.loading) {
                    add(MenuItem.Action("Loading…", enabled = false))
                } else {
                    val compatError =
                        state.config?.extras?.get(AudioStreamCapabilities.KEY_COMPATIBILITY_ERROR)
                            ?.takeIf { it.isNotBlank() }
                    if (compatError != null) {
                        add(
                            MenuItem.Action(
                                label = "Version mismatch",
                                subLabel = compatError,
                                enabled = false,
                                icon = pixelIcon(R.drawable.ic_pixel_warning),
                            )
                        )
                    }
                    add(
                        MenuItem.Toggle(
                            label = "Enabled",
                            enabled = state.canEdit,
                            checked = state.enabled,
                            icon = pixelIcon(R.drawable.ic_pixel_power),
                            onToggle = onToggleEnabled,
                        )
                    )
                    if (state.connected) {
                        add(
                            MenuItem.Action(
                                label = if (state.refreshingCatalog) "Stop refresh" else "Refresh library",
                                subLabel =
                                    if (state.refreshingCatalog) "Loading songs and playlists…"
                                    else
                                        state.catalog?.let {
                                            "${it.tracks.size} songs · ${it.playlists.size} playlists"
                                        } ?: "Load songs and playlists",
                                enabled = state.canEdit || state.refreshingCatalog,
                                icon =
                                    pixelIcon(
                                        if (state.refreshingCatalog) R.drawable.ic_pixel_close
                                        else R.drawable.ic_pixel_refresh
                                    ),
                                onClick = if (state.refreshingCatalog) onCancelRefresh else onRefresh,
                            )
                        )
                        add(
                            MenuItem.Choice(
                                label = "Offline mode",
                                subLabel = offlineModeLabel(state.contentMode),
                                enabled = state.canEdit,
                                icon = pixelIcon(R.drawable.ic_pixel_download),
                                onClick = { showOfflineModePicker = true },
                            )
                        )
                        if (state.contentMode == SyncContentMode.SELECTED_PLAYLISTS) {
                            add(
                                MenuItem.Nav(
                                    label = "Choose playlists",
                                    subLabel =
                                        if (state.refreshingCatalog) "Loading…"
                                        else "${state.selection.size} selected",
                                    enabled = state.canEdit,
                                    icon = pixelIcon(R.drawable.ic_pixel_playlist),
                                    onClick = onPlaylists,
                                )
                            )
                        }
                        if (state.contentMode != SyncContentMode.NONE) {
                            add(
                                MenuItem.Action(
                                    label = "Download now",
                                    subLabel =
                                        when (state.nextStep) {
                                            SyncSetupStep.FOLDER ->
                                                "Restore access to your custom folder"
                                            SyncSetupStep.MUSIC -> "Choose playlists first"
                                            else -> null
                                        },
                                    enabled = state.canEdit,
                                    icon = pixelIcon(R.drawable.ic_pixel_download),
                                    onClick = onDownload,
                                )
                            )
                        }
                        if (state.provider.supportsTranscoding) {
                            val transcode = state.config?.transcodeOnMetered == true
                            val bitrate = state.config?.transcodeBitrateKbps ?: 192
                            val currentQuality =
                                mobileQualityChoices.firstOrNull {
                                    it.transcodeOnMetered == transcode &&
                                        (!transcode || it.bitrateKbps == bitrate)
                                } ?: mobileQualityChoices.first()
                            add(
                                MenuItem.Choice(
                                    label = "Mobile quality",
                                    subLabel = currentQuality.shortLabel,
                                    enabled = state.canEdit,
                                    icon = pixelIcon(R.drawable.ic_pixel_wifi),
                                    onClick = { showQualityPicker = true },
                                )
                            )
                        }
                    }
                    add(
                        MenuItem.Nav(
                            label = "Connection",
                            subLabel =
                                if (state.connected) {
                                    val host = syncHostLabel(state.url)
                                    if (state.username.isNotBlank()) "${state.username} · $host"
                                    else host
                                } else {
                                    "Sign in to load this library"
                                },
                            enabled = state.canEdit,
                            icon =
                                pixelIcon(
                                    if (state.connected) R.drawable.ic_pixel_link
                                    else R.drawable.ic_pixel_key
                                ),
                            onClick = onConnection,
                        )
                    )
                    add(
                        MenuItem.Destructive(
                            label = "Remove library",
                            enabled = !state.saving,
                            icon = pixelIcon(R.drawable.ic_pixel_delete),
                            onClick = { showRemoveConfirm = true },
                        )
                    )
                }
            }
        )
    }

    if (showOfflineModePicker) {
        WheelChoicePicker(
            title = "Offline mode",
            options =
                listOf(
                    ChoiceOption(
                        SyncContentMode.NONE,
                        "None",
                        "Stream only, or keep individual items offline",
                    ),
                    ChoiceOption(
                        SyncContentMode.SELECTED_PLAYLISTS,
                        "Selected playlists",
                        "Keep chosen playlists downloaded",
                    ),
                    ChoiceOption(
                        SyncContentMode.ALL,
                        "All music",
                        "Keep the entire library downloaded",
                    ),
                ),
            selected = state.contentMode,
            onSelect = onMode,
            onDismiss = { showOfflineModePicker = false },
        )
    }

    if (showQualityPicker) {
        val transcode = state.config?.transcodeOnMetered == true
        val bitrate = state.config?.transcodeBitrateKbps ?: 192
        val currentChoice =
            mobileQualityChoices.firstOrNull {
                it.transcodeOnMetered == transcode &&
                    (!transcode || it.bitrateKbps == bitrate)
            } ?: mobileQualityChoices.first()
        WheelChoicePicker(
            title = "Mobile quality",
            options =
                mobileQualityChoices.map { choice ->
                    ChoiceOption(
                        choice,
                        choice.label,
                        if (!choice.transcodeOnMetered) "Stream source files on mobile data"
                        else "Transcode to MP3 ${choice.bitrateKbps} kbps on mobile data",
                    )
                },
            selected = currentChoice,
            onSelect = { choice ->
                onStreamingQuality(choice.transcodeOnMetered, choice.bitrateKbps)
            },
            onDismiss = { showQualityPicker = false },
        )
    }

    if (showRemoveConfirm) {
        WheelConfirmSheet(
            title = "Remove ${state.displayName}?",
            message = "Songs from this library will be removed from Cymatic and local playlists.",
            actions =
                listOf(
                    ConfirmAction(
                        label = "Remove (keep downloads)",
                        destructive = true,
                        enabled = !state.saving,
                    ) {
                        showRemoveConfirm = false
                        onRemove(false)
                    },
                    ConfirmAction(
                        label = "Remove & delete downloads",
                        destructive = true,
                        enabled = !state.saving,
                    ) {
                        showRemoveConfirm = false
                        onRemove(true)
                    },
                ),
            onDismiss = { showRemoveConfirm = false },
        )
    }
}
