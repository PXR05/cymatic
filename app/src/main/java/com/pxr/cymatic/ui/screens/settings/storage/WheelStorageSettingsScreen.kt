package com.pxr.cymatic.ui.screens.settings.storage

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.pxr.cymatic.R
import com.pxr.cymatic.data.media.syncAudioFilesToDb
import com.pxr.cymatic.data.store.SettingsStore
import com.pxr.cymatic.ui.components.common.ConfirmAction
import com.pxr.cymatic.ui.components.common.WheelConfirmSheet
import com.pxr.cymatic.ui.components.list.MenuItem
import com.pxr.cymatic.ui.components.list.MenuList
import com.pxr.cymatic.ui.components.pixelIcon
import com.pxr.cymatic.ui.components.screen.BaseScreen
import com.pxr.cymatic.ui.locals.LocalNavController
import com.pxr.cymatic.ui.navigation.Screen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun WheelStorageSettingsScreen(
    directories: List<String>,
    hasPermission: Boolean,
    onGrantPermission: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val nav = LocalNavController.current
    val scope = rememberCoroutineScope()
    val scanAll by
        SettingsStore.scanAllMediaFlow.collectAsState(initial = SettingsStore.currentScanAllMedia)
    var scanning by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var removeDirectory by remember { mutableStateOf<String?>(null) }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null)
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                    scope.launch { SettingsStore.addScanDirectory(uri.toString()) }
                }
                    .onFailure { result = "Could not access that folder" }
        }
    BaseScreen(title = "Storage", onBackClick = { nav.popBackStack() }, modifier = modifier) {
        MenuList(
            buildList {
                add(
                    MenuItem.Nav(
                        label = "Scan status",
                        subLabel = result ?: if (scanning) "Scanning" else "Last scan details",
                        icon = pixelIcon(R.drawable.ic_pixel_info),
                    ) {
                        nav.navigate(Screen.ScanStatus.route)
                    }
                )
                if (!hasPermission)
                    add(
                        MenuItem.Action(
                            label = "Grant permission",
                            subLabel = "Storage access required",
                            icon = pixelIcon(R.drawable.ic_pixel_lock),
                            onClick = onGrantPermission,
                        )
                    )
                add(
                    MenuItem.Toggle(
                        label = "Scan all media",
                        icon = pixelIcon(R.drawable.ic_pixel_storage),
                        enabled = !scanning,
                        checked = scanAll,
                    ) { enabled ->
                        scope.launch { SettingsStore.setScanAllMedia(enabled) }
                    }
                )
                add(
                    MenuItem.Action(
                        label = "Rescan",
                        subLabel = if (scanning) "Scanning" else "Refresh local music",
                        icon = pixelIcon(R.drawable.ic_pixel_refresh),
                        enabled = !scanning,
                    ) {
                        scanning = true
                        scope.launch {
                            try {
                                val start = System.currentTimeMillis()
                                val files =
                                    withContext(Dispatchers.IO) {
                                        syncAudioFilesToDb(context, directories, scanAll)
                                    }
                                val end = System.currentTimeMillis()
                                SettingsStore.setLastScanTimeMs(end)
                                SettingsStore.setLastScanCount(files.size.toLong())
                                SettingsStore.setLastScanDurationMs(end - start)
                                result = "${files.size} files scanned"
                            } catch (e: Exception) {
                                result = "Scan failed: ${e.message}"
                            } finally {
                                scanning = false
                            }
                        }
                    }
                )
                add(
                    MenuItem.Action(
                        label = "Add directory",
                        icon = pixelIcon(R.drawable.ic_pixel_folder_add),
                        enabled = !scanning,
                    ) {
                        picker.launch(null)
                    }
                )
                directories.forEach { directory ->
                    add(
                        MenuItem.Destructive(
                            label =
                                Uri.parse(directory).lastPathSegment?.substringAfterLast(':')
                                    ?: directory,
                            subLabel = "Remove from scan list",
                            icon = pixelIcon(R.drawable.ic_pixel_folder),
                            enabled = !scanning,
                            key = directory,
                        ) {
                            removeDirectory = directory
                        }
                    )
                }
            }
        )
    }
    removeDirectory?.let { directory ->
        val label = Uri.parse(directory).lastPathSegment?.substringAfterLast(':') ?: directory
        WheelConfirmSheet(
            title = "Remove directory?",
            message = "Stop scanning $label for local music. Files on disk are kept.",
            actions =
                listOf(
                    ConfirmAction(
                        label = "Remove",
                        destructive = true,
                    ) {
                        scope.launch { SettingsStore.removeScanDirectory(directory) }
                        removeDirectory = null
                    }
                ),
            onDismiss = { removeDirectory = null },
        )
    }
}
