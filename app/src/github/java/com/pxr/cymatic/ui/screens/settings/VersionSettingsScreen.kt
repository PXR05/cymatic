package com.pxr.cymatic.ui.screens.settings

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pxr.cymatic.R
import com.pxr.cymatic.ui.components.common.ReadingScreen
import com.pxr.cymatic.ui.components.list.MenuItem
import com.pxr.cymatic.ui.components.list.MenuList
import com.pxr.cymatic.ui.components.pixelIcon
import com.pxr.cymatic.ui.components.screen.BaseScreen
import com.pxr.cymatic.ui.locals.LocalNavController
import com.pxr.cymatic.ui.navigation.Screen
import com.pxr.cymatic.update.ApkDeltaUpdater
import com.pxr.cymatic.update.UpdateProgress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

private const val GITHUB_OWNER = "pxr05"
private const val GITHUB_REPO = "cymatic"

internal data class ReleaseInfo(
    val versionName: String,
    val versionUrl: String,
    val changelog: String,
    val apkUrl: String?,
    val apkName: String? = null,
    val deltaManifestUrl: String? = null,
)

@Composable
internal fun VersionSettingsScreen(
    modifier: Modifier = Modifier,
    model: VersionSettingsViewModel = viewModel(),
    pageRoute: String = Screen.VersionSettings.route,
) {
    val navController = LocalNavController.current
    val context = LocalContext.current
    val currentVersion = remember { getCurrentVersion(context) }

    fun checkUpdates() = model.checkUpdates()

    fun download(release: ReleaseInfo) = model.downloadUpdate(context, release)

    LaunchedEffect(pageRoute) {
        if (pageRoute == Screen.Changelog.route && model.latestRelease == null) checkUpdates()
    }
    if (pageRoute == Screen.VersionSettings.route) {
        BaseScreen(
            title = "Version",
            onBackClick = { navController.popBackStack() },
            modifier = modifier,
        ) {
            MenuList(
                buildList {
                    add(
                        MenuItem.Action(
                            label = "Current version",
                            subLabel = "${currentVersion.name} (${currentVersion.code})",
                            icon = pixelIcon(R.drawable.ic_pixel_tag),
                            enabled = false,
                        )
                    )
                    add(
                        MenuItem.Action(
                            label = "Check updates",
                            subLabel = if (model.isChecking) "Checking" else null,
                            icon = pixelIcon(R.drawable.ic_pixel_refresh),
                            enabled = !model.isChecking,
                            onClick = ::checkUpdates,
                        )
                    )
                    model.latestRelease?.let { release ->
                        add(
                            MenuItem.Action(
                                label = "Latest version",
                                subLabel = release.versionName,
                                icon = pixelIcon(R.drawable.ic_pixel_tag),
                                enabled = false,
                            )
                        )
                        add(
                            MenuItem.Nav("GitHub", icon = pixelIcon(R.drawable.ic_pixel_github)) {
                                openUrl(context, release.versionUrl)
                            }
                        )
                        add(
                            MenuItem.Nav(
                                label = "Changelog",
                                icon = pixelIcon(R.drawable.ic_pixel_document),
                            ) {
                                navController.navigate(Screen.Changelog.route)
                            }
                        )
                        add(
                            MenuItem.Action(
                                label = "Download",
                                subLabel =
                                    if (release.apkUrl == null) "No APK available"
                                    else model.downloadStatus,
                                icon = pixelIcon(R.drawable.ic_pixel_download),
                                enabled = release.apkUrl != null && !model.isDownloading,
                            ) {
                                download(release)
                            }
                        )
                    }
                    if (model.downloadedApkUri != null)
                        add(
                            MenuItem.Action(
                                label = "Install update",
                                icon = pixelIcon(R.drawable.ic_pixel_check),
                            ) {
                                installApk(
                                    context,
                                    model.downloadedApkUri,
                                )
                            }
                        )
                    model.errorMessage?.let {
                        add(
                            MenuItem.Action(
                                label = "Update status",
                                subLabel = it,
                                icon = pixelIcon(R.drawable.ic_pixel_warning),
                                enabled = false,
                            )
                        )
                    }
                }
            )
        }
    }
    if (pageRoute == Screen.Changelog.route) {
        ReadingScreen("Changelog", { navController.popBackStack() }) {
            Text(
                model.latestRelease
                    ?.changelog
                    ?.replace("\r\n", "\n")
                    ?.replace(Regex("\n{3,}"), "\n\n")
                    ?.ifBlank { "No changelog provided." } ?: "No changelog provided."
            )
        }
    }
}

private suspend fun fetchLatestRelease(): ReleaseInfo? =
    withContext(Dispatchers.IO) {
        val url = URL("https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest")
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.connectTimeout = 10000
            connection.readTimeout = 10000
            connection.inputStream.bufferedReader().use { reader ->
                val response = reader.readText()
                val json = JSONObject(response)
                val tagName = json.optString("tag_name", "")
                val htmlUrl = json.optString("html_url", "")
                val body = json.optString("body", "")
                val assets = json.optJSONArray("assets")
                var apkUrl: String? = null
                var apkName: String? = null
                var fallbackDeltaUrl: String? = null
                val deltaUrlsByName = HashMap<String, String>()
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.getJSONObject(i)
                        val name = asset.optString("name")
                        val downloadUrl = asset.optString("browser_download_url")
                        if (apkUrl == null && isPlayerApk(name)) {
                            apkUrl = downloadUrl
                            apkName = name
                        } else if (isPlayerDeltaManifest(name)) {
                            deltaUrlsByName[name] = downloadUrl
                            if (fallbackDeltaUrl == null) {
                                fallbackDeltaUrl = downloadUrl
                            }
                        }
                    }
                }
                val deltaManifestUrl =
                    apkName?.let { deltaUrlsByName["$it$DELTA_MANIFEST_SUFFIX"] } ?: fallbackDeltaUrl
                if (tagName.isNotBlank()) {
                    ReleaseInfo(
                        versionName = tagName.trimStart('v', 'V'),
                        versionUrl = htmlUrl,
                        changelog = body,
                        apkUrl = apkUrl,
                        apkName = apkName,
                        deltaManifestUrl = deltaManifestUrl,
                    )
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }

private fun installApk(context: Context, apkUri: Uri?) {
    val uri = apkUri ?: return
    if (!context.packageManager.canRequestPackageInstalls()) {
        val intent =
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = "package:${context.packageName}".toUri()
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        context.startActivity(intent)
        return
    }
    val intent =
        Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    context.startActivity(intent)
}

private fun openUrl(context: Context, url: String) {
    val intent = Intent(Intent.ACTION_VIEW, url.toUri())
    context.startActivity(intent)
}

private data class AppVersion(
    val name: String,
    val code: Long,
)

private fun getCurrentVersion(context: Context): AppVersion {
    return try {
        val info =
            if (Build.VERSION.SDK_INT >= 33) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
        AppVersion(
            name = info.versionName ?: "0.0.0",
            code = PackageInfoCompat.getLongVersionCode(info),
        )
    } catch (_: Exception) {
        AppVersion(name = "0.0.0", code = 0L)
    }
}

internal class VersionSettingsViewModel : ViewModel() {
    var isChecking by mutableStateOf(false)
    var errorMessage by mutableStateOf<String?>(null)
    var latestRelease by mutableStateOf<ReleaseInfo?>(null)
    var isDownloading by mutableStateOf(false)
    var downloadStatus by mutableStateOf("Idle")
    var downloadedApkUri by mutableStateOf<Uri?>(null)

    fun checkUpdates() {
        if (isChecking) return
        isChecking = true
        errorMessage = null
        viewModelScope.launch {
            try {
                val result = fetchLatestRelease()
                if (result != null) latestRelease = result
                else errorMessage = "Unable to check for updates."
            } finally {
                isChecking = false
            }
        }
    }

    fun downloadUpdate(context: Context, release: ReleaseInfo) {
        val apkUrl = release.apkUrl ?: return
        if (isDownloading) return

        val appContext = context.applicationContext
        isDownloading = true
        errorMessage = null
        downloadedApkUri = null
        downloadStatus = "Starting"

        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val updatesDir = File(appContext.cacheDir, "updates").apply { mkdirs() }
                    updatesDir.listFiles()?.forEach { it.delete() }

                    val targetName =
                        release.apkName ?: "${PLAYER_APK_PREFIX}${release.versionName}.apk"
                    val outputFile = File(updatesDir, targetName)
                    val installedApk = File(appContext.applicationInfo.sourceDir)

                    val onProgress: (UpdateProgress) -> Unit = { progress ->
                        val formatted = formatProgressStatus(progress)
                        viewModelScope.launch(Dispatchers.Main) {
                            downloadStatus = formatted
                        }
                    }

                    val deltaUrl = release.deltaManifestUrl
                    if (deltaUrl != null && installedApk.canRead()) {
                        try {
                            ApkDeltaUpdater.downloadWithDelta(
                                installedApk = installedApk,
                                apkUrl = apkUrl,
                                deltaManifestUrl = deltaUrl,
                                outputFile = outputFile,
                                onProgress = onProgress,
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            ApkDeltaUpdater.downloadFullApk(
                                apkUrl = apkUrl,
                                outputFile = outputFile,
                                onProgress = onProgress,
                            )
                        }
                    } else {
                        ApkDeltaUpdater.downloadFullApk(
                            apkUrl = apkUrl,
                            outputFile = outputFile,
                            onProgress = onProgress,
                        )
                    }
                }

                val authority = "${appContext.packageName}.updates"
                downloadedApkUri = FileProvider.getUriForFile(appContext, authority, result.apkFile)
                val savedBytes = (result.totalBytes - result.downloadedBytes).coerceAtLeast(0L)
                downloadStatus =
                    if (result.usedDelta && savedBytes > 0L) {
                        "Downloaded (saved ${formatMb(savedBytes)})"
                    } else {
                        "Downloaded"
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                downloadStatus = "Download failed"
                errorMessage = e.message ?: "Unable to download update."
            } finally {
                isDownloading = false
            }
        }
    }
}

private fun formatProgressStatus(progress: UpdateProgress): String {
    if (progress.totalDownloadBytes <= 0L) {
        return progress.phase
    }
    return "${progress.phase} (${formatMb(progress.downloadedBytes)} / ${formatMb(progress.totalDownloadBytes)})"
}

private fun formatMb(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f MB", mb)
}
