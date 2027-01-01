package com.pxr.cymatic.ui.screens.settings.sync

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.pxr.cymatic.R
import com.pxr.cymatic.sync.SyncNetwork
import com.pxr.cymatic.sync.SyncProgress
import com.pxr.cymatic.ui.components.list.MenuItem
import com.pxr.cymatic.ui.components.list.MenuList
import com.pxr.cymatic.ui.components.pixelIcon
import com.pxr.cymatic.ui.components.screen.BaseScreen

@Composable
internal fun RemoteLibraryPage(
    state: LibrarySyncSettingsState,
    onBack: () -> Unit,
    onLibraries: () -> Unit,
    onQueue: () -> Unit,
    onSyncAndStorage: () -> Unit,
    onHelp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BaseScreen("Remote libraries", onBack, modifier = modifier) {
        MenuList(
            buildList {
                if (state.loading) {
                    add(MenuItem.Action("Loading…", enabled = false))
                } else {
                    val count = state.sources.size
                    val countLabel =
                        when (count) {
                            0 -> "Add a remote music server"
                            1 -> "1 server"
                            else -> "$count servers"
                        }
                    add(
                        MenuItem.Nav(
                            label = "Libraries",
                            subLabel =
                                if (count == 0) countLabel
                                else "$countLabel · ${state.sources.joinToString(" · ") { it.config.displayName }}",
                            subLabelMaxLines = 1,
                            enabled = !state.saving,
                            icon = pixelIcon(R.drawable.ic_pixel_server),
                            onClick = onLibraries,
                        )
                    )
                    if (count > 0) {
                        val queueSummary =
                            when {
                                state.refreshingCatalog -> "Refreshing…"
                                state.progress is SyncProgress.Downloading -> {
                                    val p = state.progress
                                    "${p.current}/${p.total}"
                                }
                                state.progress is SyncProgress.Preparing -> "Preparing"
                                state.progress is SyncProgress.Cancelling -> "Stopping…"
                                state.progress is SyncProgress.Failed -> "Needs attention"
                                state.starting -> "Starting…"
                                else -> "Idle"
                            }
                        add(
                            MenuItem.Nav(
                                label = "Download queue",
                                subLabel = queueSummary,
                                icon = pixelIcon(R.drawable.ic_pixel_download),
                                onClick = onQueue,
                            )
                        )
                        val scheduleSummary =
                            when (state.network) {
                                SyncNetwork.NEVER -> "Off"
                                SyncNetwork.WIFI -> "Wi-Fi · ${shortIntervalLabel(state.interval)}"
                                SyncNetwork.ANY -> "Any · ${shortIntervalLabel(state.interval)}"
                            }
                        add(
                            MenuItem.Nav(
                                label = "Sync & storage",
                                subLabel = scheduleSummary,
                                enabled = state.canEdit,
                                icon = pixelIcon(R.drawable.ic_pixel_settings),
                                onClick = onSyncAndStorage,
                            )
                        )
                    }
                    add(
                        MenuItem.Nav(
                            label = "Help",
                            icon = pixelIcon(R.drawable.ic_pixel_help),
                            onClick = onHelp,
                        )
                    )
                }
            }
        )
    }
}

private fun shortIntervalLabel(hours: Long): String =
    when (hours) {
        168L -> "Weekly"
        else -> "$hours h"
    }
