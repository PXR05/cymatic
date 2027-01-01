package com.pxr.cymatic.ui.screens.settings.sync

import androidx.compose.runtime.Composable
import com.pxr.cymatic.R
import com.pxr.cymatic.sync.RemoteProvider
import com.pxr.cymatic.ui.components.list.MenuItem
import com.pxr.cymatic.ui.components.list.MenuList
import com.pxr.cymatic.ui.components.pixelIcon

internal enum class AddSourceMethod(
    val arg: String,
    val label: String,
    val provider: RemoteProvider,
    val useApiKey: Boolean,
) {
    AUDIOSTREAM("audiostream", "AudioStream", RemoteProvider.AUDIOSTREAM, false),
    SUBSONIC_PASSWORD("subsonic_password", "Subsonic (Password)", RemoteProvider.SUBSONIC, false),
    SUBSONIC_API_KEY("subsonic_api_key", "Subsonic (API key)", RemoteProvider.SUBSONIC, true);

    companion object {
        fun from(value: String?): AddSourceMethod =
            entries.firstOrNull { it.arg == value }
                ?: if (value == RemoteProvider.SUBSONIC.value) SUBSONIC_PASSWORD else AUDIOSTREAM
    }
}

@Composable
internal fun AddRemoteSourcePage(
    onDismiss: () -> Unit,
    onSelect: (AddSourceMethod) -> Unit,
) {
    SyncSettingsPage("Add library", onDismiss) {
        MenuList(
            listOf(
                MenuItem.Nav(
                    label = "AudioStream",
                    subLabel = "Self-hosted AudioStream server",
                    icon = pixelIcon(R.drawable.ic_pixel_server),
                    onClick = { onSelect(AddSourceMethod.AUDIOSTREAM) },
                ),
                MenuItem.Nav(
                    label = "Subsonic (Password)",
                    subLabel = "Subsonic / Navidrome username & password",
                    icon = pixelIcon(R.drawable.ic_pixel_lock),
                    onClick = { onSelect(AddSourceMethod.SUBSONIC_PASSWORD) },
                ),
                MenuItem.Nav(
                    label = "Subsonic (API key)",
                    subLabel = "OpenSubsonic API key",
                    icon = pixelIcon(R.drawable.ic_pixel_key),
                    onClick = { onSelect(AddSourceMethod.SUBSONIC_API_KEY) },
                ),
            )
        )
    }
}
