package com.pxr.cymatic.ui.screens.settings

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pxr.cymatic.R
import com.pxr.cymatic.ui.components.common.ReadingScreen
import com.pxr.cymatic.ui.components.list.MenuItem
import com.pxr.cymatic.ui.components.list.MenuList
import com.pxr.cymatic.ui.components.pixelIcon
import com.pxr.cymatic.ui.components.screen.BaseScreen
import com.pxr.cymatic.ui.locals.LocalNavController
import com.pxr.cymatic.ui.navigation.Screen

@Composable
internal fun VersionSettingsScreen(
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") model: VersionSettingsViewModel = viewModel(),
    pageRoute: String = Screen.VersionSettings.route,
) {
    val navController = LocalNavController.current
    val context = LocalContext.current
    val currentVersion = remember { getCurrentVersion(context) }

    if (pageRoute == Screen.VersionSettings.route) {
        BaseScreen(
            title = "Version",
            onBackClick = { navController.popBackStack() },
            modifier = modifier,
        ) {
            MenuList(
                listOf(
                    MenuItem.Action(
                        label = "Current version",
                        subLabel = "${currentVersion.name} (${currentVersion.code})",
                        icon = pixelIcon(R.drawable.ic_pixel_tag),
                        enabled = false,
                    ),
                    MenuItem.Action(
                        label = "Distribution",
                        subLabel = "Google Play",
                        icon = pixelIcon(R.drawable.ic_pixel_check),
                        enabled = false,
                    ),
                    MenuItem.Nav(
                        label = "GitHub",
                        icon = pixelIcon(R.drawable.ic_pixel_github),
                    ) {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, "https://github.com/PXR05/cymatic".toUri())
                        )
                    },
                )
            )
        }
    }
    if (pageRoute == Screen.Changelog.route) {
        ReadingScreen("Changelog", { navController.popBackStack() }) {
            Text("Updates are managed through Google Play.")
        }
    }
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

internal class VersionSettingsViewModel : ViewModel()
