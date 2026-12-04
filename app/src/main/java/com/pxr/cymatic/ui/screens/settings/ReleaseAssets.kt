package com.pxr.cymatic.ui.screens.settings

internal const val PLAYER_APK_PREFIX = "cymatic-player-"
internal const val DELTA_MANIFEST_SUFFIX = ".delta.json"

internal fun isPlayerApk(name: String): Boolean =
    name.startsWith(PLAYER_APK_PREFIX) && name.endsWith(".apk")

internal fun isPlayerDeltaManifest(name: String): Boolean =
    name.startsWith(PLAYER_APK_PREFIX) && name.endsWith(".apk$DELTA_MANIFEST_SUFFIX")
