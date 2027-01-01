package com.pxr.cymatic.ui.screens.settings.sync

import android.app.Application
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pxr.cymatic.R
import com.pxr.cymatic.data.model.LibraryFilter
import com.pxr.cymatic.data.store.LibraryFilterStore
import com.pxr.cymatic.sync.SyncContentMode
import com.pxr.cymatic.sync.SyncProgress
import com.pxr.cymatic.ui.components.common.ScreenBackHandler
import com.pxr.cymatic.ui.components.list.MenuItem
import com.pxr.cymatic.ui.components.list.MenuList
import com.pxr.cymatic.ui.components.pixelIcon
import com.pxr.cymatic.ui.locals.LocalNavController
import com.pxr.cymatic.ui.navigation.Screen

@Composable
internal fun LibrarySyncSettingsScreen(
    model: LibrarySyncSettingsViewModel,
    pageRoute: String = Screen.LibrarySyncSettings.route,
    sourceId: String? = null,
    providerArg: String? = null,
    modifier: Modifier = Modifier,
) {
    val state by model.state.collectAsState()
    val nav = LocalNavController.current
    val application = LocalContext.current.applicationContext as Application
    val sourceModel: RemoteSourceViewModel? =
        sourceId?.let { id ->
            viewModel(
                key = "remote_source_$id",
                factory = RemoteSourceViewModel.factory(application, id),
            )
        }
    val sourceState = sourceModel?.state?.collectAsState()?.value

    val error =
        sourceState?.message
            ?: state.message
            ?: (state.progress as? SyncProgress.Failed)?.message
    val folderPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) {
            it?.let(model::setDirectory)
        }

    fun open(route: String) {
        nav.navigate(route) { launchSingleTop = true }
    }

    fun close() {
        val saving = state.saving || sourceState?.saving == true
        if (
            pageRoute == Screen.SyncAddSourceConnection.route ||
            pageRoute == Screen.SyncSourceConnection.route ||
            pageRoute == Screen.SyncSourcePlaylists.route
        ) {
            if (saving) return
            if (pageRoute == Screen.SyncSourcePlaylists.route) sourceModel?.commitPlaylists()
            else {
                model.connectionPassword = ""
                model.connectionApiKey = ""
                sourceModel?.connectionPassword = ""
                sourceModel?.connectionApiKey = ""
            }
        }
        nav.popBackStack()
    }
    if (pageRoute != Screen.SyncAddSourceConnection.route) {
        ScreenBackHandler(onBack = ::close)
    }
    LaunchedEffect(state.loading, error, pageRoute) {
        if (!state.loading && error != null && error != model.lastPresentedError) {
            model.lastPresentedError = error
            model.errorDetails = error
            if (pageRoute != Screen.SyncError.route) open(Screen.SyncError.route)
        }
        if (error == null && pageRoute != Screen.SyncError.route) {
            model.lastPresentedError = null
        }
    }
    fun chooseFolder() {
        folderPicker.launch(state.directory.takeIf(String::isNotBlank)?.let(Uri::parse))
    }

    fun downloadAll() {
        when (state.nextStep) {
            SyncSetupStep.CONNECTION -> open(Screen.SyncAddSource.route)
            SyncSetupStep.FOLDER -> chooseFolder()
            SyncSetupStep.MUSIC -> open(Screen.AllSongs.createRoute())
            null -> model.startSyncAll()
        }
    }

    fun downloadSource() {
        val current = sourceState ?: return
        val sm = sourceModel
        val id = sm.sourceId
        when (current.nextStep) {
            SyncSetupStep.CONNECTION -> open(Screen.SyncSourceConnection.createRoute(id))
            SyncSetupStep.FOLDER -> chooseFolder()
            SyncSetupStep.MUSIC ->
                if (current.contentMode == SyncContentMode.NONE) open(Screen.AllSongs.createRoute())
                else open(Screen.SyncSourcePlaylists.createRoute(id))

            null -> sm.startSync()
        }
    }

    when (pageRoute) {
        Screen.LibrarySyncSettings.route -> {
            RemoteLibraryPage(
                state = state,
                onBack = { nav.popBackStack() },
                onLibraries = {
                    if (state.sources.isEmpty()) open(Screen.SyncAddSource.route)
                    else open(Screen.SyncConnections.route)
                },
                onQueue = { open(Screen.SyncStatus.route) },
                onSyncAndStorage = { open(Screen.SyncAdvanced.route) },
                onHelp = { open(Screen.SyncHelp.route) },
                modifier = modifier,
            )
        }

        Screen.SyncConnections.route -> {
            SyncSettingsPage("Libraries", ::close) {
                MenuList(
                    buildList {
                        if (state.loading) {
                            add(MenuItem.Action("Loading…", enabled = false))
                        } else {
                            state.sources.forEach { summary ->
                                add(
                                    MenuItem.Nav(
                                        label = summary.config.displayName,
                                        subLabel = summary.subtitle,
                                        enabled = !state.saving,
                                        key = summary.config.id,
                                        icon = pixelIcon(R.drawable.ic_pixel_server),
                                        onClick = {
                                            open(Screen.SyncSource.createRoute(summary.config.id))
                                        },
                                    )
                                )
                            }
                            add(
                                MenuItem.Nav(
                                    label = "Add library",
                                    subLabel =
                                        if (state.sources.isEmpty()) "Connect a remote music server"
                                        else "Connect another remote library",
                                    enabled = state.canEdit,
                                    icon = pixelIcon(R.drawable.ic_pixel_add),
                                    onClick = { open(Screen.SyncAddSource.route) },
                                )
                            )
                        }
                    }
                )
            }
        }

        Screen.SyncAddSource.route -> {
            AddRemoteSourcePage(
                onDismiss = ::close,
                onSelect = { method ->
                    model.connectionPassword = ""
                    model.connectionApiKey = ""
                    open(Screen.SyncAddSourceConnection.createRoute(method.arg))
                },
            )
        }

        Screen.SyncAddSourceConnection.route -> {
            val method = AddSourceMethod.from(providerArg)
            AddRemoteSourceConnectionPage(
                method = method,
                saving = state.saving,
                running = state.running,
                onDismiss = ::close,
                onConnect = { url, username, password, apiKey, displayName ->
                    model.addSource(
                        method.provider,
                        url,
                        username,
                        password,
                        apiKey,
                        displayName,
                    ) { created ->
                        if (!nav.popBackStack(Screen.SyncConnections.route, inclusive = false)) {
                            nav.popBackStack(Screen.LibrarySyncSettings.route, inclusive = false)
                        }
                        open(Screen.SyncSource.createRoute(created.id))
                    }
                },
                password = model.connectionPassword,
                onPasswordChange = { model.connectionPassword = it },
                apiKey = model.connectionApiKey,
                onApiKeyChange = { model.connectionApiKey = it },
            )
        }

        Screen.SyncSource.route -> {
            val current = sourceState
            val sm = sourceModel
            if (current != null) {
                val id = sm.sourceId
                RemoteSourcePage(
                    state = current,
                    onDismiss = ::close,
                    onConnection = { open(Screen.SyncSourceConnection.createRoute(id)) },
                    onRefresh = sm::refreshLibrary,
                    onCancelRefresh = sm::cancel,
                    onMode = sm::setContentMode,
                    onPlaylists = {
                        open(Screen.SyncSourcePlaylists.createRoute(id))
                        if (current.catalog == null) sm.refreshLibrary()
                    },
                    onDownload = ::downloadSource,
                    onStreamingQuality = sm::setStreamingQuality,
                    onToggleEnabled = { sm.setEnabled(it) },
                    onRemove = { deleteDownloads ->
                        sm.remove(deleteDownloads) {
                            if (!nav.popBackStack(Screen.SyncConnections.route, inclusive = false)) {
                                nav.popBackStack(Screen.LibrarySyncSettings.route, inclusive = false)
                            }
                        }
                    },
                )
            }
        }

        Screen.SyncSourceConnection.route -> {
            val current = sourceState
            val sm = sourceModel
            if (current != null) {
                SyncConnectionPage(
                    provider = current.provider,
                    initialUrl = current.url,
                    initialUsername = current.username,
                    initialDisplayName = current.config?.displayName.orEmpty(),
                    hasSavedCredentials = current.hasCredentials,
                    saving = current.saving,
                    running = current.running,
                    connected = current.connected,
                    onDismiss = ::close,
                    onSave = { url, username, password, apiKey, displayName ->
                        sm.saveConnection(url, username, password, apiKey, displayName)
                    },
                    onDisplayNameSave = sm::updateDisplayName,
                    onCheck = sm::refreshLibrary,
                    password = sm.connectionPassword,
                    onPasswordChange = { sm.connectionPassword = it },
                    apiKey = sm.connectionApiKey,
                    onApiKeyChange = { sm.connectionApiKey = it },
                )
            }
        }

        Screen.SyncSourcePlaylists.route -> {
            val current = sourceState
            val sm = sourceModel
            if (current != null) {
                SyncPlaylistsPage(current, ::close, sm::setPlaylists, sm::refreshLibrary)
            }
        }

        Screen.SyncAdvanced.route ->
            SyncAdvancedPage(
                state = state,
                onDismiss = ::close,
                onFolder = ::chooseFolder,
                onManagedStorage = model::useManagedStorage,
                onLayout = model::setLayout,
                onNetwork = model::setNetwork,
                onInterval = model::setInterval,
            )

        Screen.SyncStatus.route ->
            SyncStatusPage(
                state,
                ::close,
                ::downloadAll,
                model::cancel,
                onOfflineLibrary = {
                    LibraryFilterStore.select(LibraryFilter.OFFLINE)
                    open(Screen.AllSongs.createRoute())
                },
            )

        Screen.SyncHelp.route -> SyncHelpPage(::close)
        Screen.SyncError.route ->
            SyncErrorPage(
                model.errorDetails ?: error ?: "No error details available",
                ::close,
            )
    }
}
