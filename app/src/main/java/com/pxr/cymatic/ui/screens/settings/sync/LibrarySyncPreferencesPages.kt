package com.pxr.cymatic.ui.screens.settings.sync

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pxr.cymatic.R
import com.pxr.cymatic.sync.SyncLayout
import com.pxr.cymatic.sync.SyncNetwork
import com.pxr.cymatic.ui.components.common.ChoiceOption
import com.pxr.cymatic.ui.components.common.WheelChoicePicker
import com.pxr.cymatic.ui.components.list.MenuItem
import com.pxr.cymatic.ui.components.list.MenuList
import com.pxr.cymatic.ui.components.pixelIcon

private val checkIntervalOptions =
    listOf(
        ChoiceOption(6L, "6 h"),
        ChoiceOption(12L, "12 h"),
        ChoiceOption(24L, "24 h"),
        ChoiceOption(168L, "Weekly"),
    )

private val folderLayoutOptions =
    listOf(
        ChoiceOption(SyncLayout.ARTIST_ALBUM_TRACKS, "Artist / Album", "Artist / Album / Track.ext"),
        ChoiceOption(SyncLayout.ALBUM_TRACKS, "Album", "Album / Track.ext"),
        ChoiceOption(SyncLayout.FLAT, "Flat", "Artist - Track.ext"),
    )

private fun autoDownloadLabel(network: SyncNetwork): String =
    when (network) {
        SyncNetwork.NEVER -> "Off"
        SyncNetwork.WIFI -> "Wi-Fi"
        SyncNetwork.ANY -> "Any network"
    }

private fun checkIntervalLabel(hours: Long): String =
    checkIntervalOptions.firstOrNull { it.value == hours }?.label ?: "$hours h"

private fun folderLayoutLabel(layout: SyncLayout): String =
    folderLayoutOptions.firstOrNull { it.value == layout }?.label ?: layout.label

@Composable
internal fun SyncAdvancedPage(
    state: LibrarySyncSettingsState,
    onDismiss: () -> Unit,
    onFolder: () -> Unit,
    onManagedStorage: () -> Unit,
    onLayout: (SyncLayout) -> Unit,
    onNetwork: (SyncNetwork) -> Unit,
    onInterval: (Long) -> Unit,
) {
    var showAutoDownloadPicker by remember { mutableStateOf(false) }
    var showIntervalPicker by remember { mutableStateOf(false) }
    var showLayoutPicker by remember { mutableStateOf(false) }

    SyncSettingsPage("Sync & storage", onDismiss) {
        MenuList(
            buildList {
                add(
                    MenuItem.Choice(
                        label = "Auto-download",
                        subLabel = autoDownloadLabel(state.network),
                        enabled = state.canEdit,
                        icon = pixelIcon(R.drawable.ic_pixel_wifi),
                        onClick = { showAutoDownloadPicker = true },
                    )
                )
                if (state.network != SyncNetwork.NEVER) {
                    add(
                        MenuItem.Choice(
                            label = "Check interval",
                            subLabel = checkIntervalLabel(state.interval),
                            enabled = state.canEdit,
                            icon = pixelIcon(R.drawable.ic_pixel_clock),
                            onClick = { showIntervalPicker = true },
                        )
                    )
                }
                add(
                    MenuItem.Nav(
                        label = "Download folder",
                        subLabel =
                            if (state.directory.isBlank()) "Managed by Cymatic"
                            else if (!state.folderAccessible) "Custom folder · access lost"
                            else syncFolderLabel(state.directory),
                        enabled = state.canEdit,
                        icon = pixelIcon(R.drawable.ic_pixel_folder),
                        onClick = onFolder,
                    )
                )
                if (state.directory.isNotBlank()) {
                    add(
                        MenuItem.Action(
                            label = "Use Cymatic storage",
                            subLabel = "No folder permission needed",
                            enabled = state.canEdit,
                            icon = pixelIcon(R.drawable.ic_pixel_storage),
                            onClick = onManagedStorage,
                        )
                    )
                }
                add(
                    MenuItem.Choice(
                        label = "Folder layout",
                        subLabel = folderLayoutLabel(state.layout),
                        enabled = state.canEdit,
                        icon = pixelIcon(R.drawable.ic_pixel_interface),
                        onClick = { showLayoutPicker = true },
                    )
                )
            }
        )
    }

    if (showAutoDownloadPicker) {
        WheelChoicePicker(
            title = "Auto-download",
            options =
                listOf(
                    ChoiceOption(SyncNetwork.NEVER, "Off", "Download manually"),
                    ChoiceOption(SyncNetwork.WIFI, "Wi-Fi", "Only check on Wi-Fi"),
                    ChoiceOption(SyncNetwork.ANY, "Any network", "Wi-Fi or mobile data"),
                ),
            selected = state.network,
            onSelect = onNetwork,
            onDismiss = { showAutoDownloadPicker = false },
        )
    }

    if (showIntervalPicker) {
        WheelChoicePicker(
            title = "Check interval",
            options = checkIntervalOptions,
            selected = state.interval,
            onSelect = onInterval,
            onDismiss = { showIntervalPicker = false },
        )
    }

    if (showLayoutPicker) {
        WheelChoicePicker(
            title = "Folder layout",
            options = folderLayoutOptions,
            selected = state.layout,
            onSelect = onLayout,
            onDismiss = { showLayoutPicker = false },
        )
    }
}

@Composable
internal fun SyncHelpPage(onDismiss: () -> Unit) {
    SyncReadingPage("Remote library help", onDismiss) {
        SyncHelpSection(
            "Connect and listen",
            "Enter your AudioStream or Subsonic server address and credentials when adding a library.",
            "Connecting adds songs, albums and playlists to your library without downloading audio. Tap a song to stream it. Playback uses its offline copy when one is available.",
        )
        SyncHelpSection(
            "Keep music offline",
            "Long press a song, playlist, album or artist and choose Keep offline. You can add more items while downloads are running.",
            "A small animated icon marks queued or processing music. Open Download queue to check progress, stop downloads or retry them.",
            "Hold Menu in the library and choose Show → Offline only to browse downloaded music. Choose Not offline to find music that still needs downloading.",
        )
        SyncHelpSection(
            "Library icons",
            "Download arrow: available offline. Half-filled circle: partially offline. Cloud: stream only.",
            "The animated loading icon returns to the availability icon when processing ends.",
        )
        SyncHelpSection(
            "Offline mode and scheduling",
            "Open a library and set Offline mode to None, Selected playlists, or All music.",
            "When offline music is first enabled, auto-download defaults to Wi-Fi. Change the network and check interval in Sync & storage.",
        )
        SyncHelpSection(
            "Download storage",
            "Cymatic manages storage automatically. Sync & storage contains custom folders and folder layout settings.",
            "Cymatic storage is private to this app and is removed when you uninstall it. Changing storage leaves existing files in place and may download another copy.",
        )
        SyncHelpSection(
            "One-way sync",
            "Library changes are imported from your server. Local files and playlist edits are not uploaded. Refreshing may replace local edits to server playlists.",
        )
    }
}

@Composable
private fun SyncHelpSection(title: String, vararg paragraphs: String) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            title,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
        )
        paragraphs.forEach { Text(it) }
    }
}
