package com.pxr.cymatic.ui.components.wheel

import android.content.Context
import android.os.CombinedVibration
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

private const val MinTickIntervalMs = 18L

@Composable
internal fun rememberWheelHaptics(): WheelHaptics {
    val context = LocalContext.current
    return remember(context) { WheelHaptics(context.applicationContext) }
}

internal class WheelHaptics(context: Context) {
    private val appContext = context.applicationContext
    private val powerManager =
        runCatching { appContext.getSystemService(PowerManager::class.java) }.getOrNull()
    private val vibratorManager =
        runCatching { appContext.getSystemService(VibratorManager::class.java) }.getOrNull()
    private val vibrator = vibratorManager?.defaultVibrator?.takeIf { it.hasVibrator() }

    private val touchAttributes =
        VibrationAttributes.Builder()
            .setUsage(VibrationAttributes.USAGE_TOUCH)
            .build()

    private val alarmAttributes =
        VibrationAttributes.Builder()
            .setUsage(VibrationAttributes.USAGE_ALARM)
            .build()

    private val tickEffect: CombinedVibration? =
        vibrator?.let {
            buildEffect(
                vibrator = it,
                predefinedEffect = VibrationEffect.EFFECT_TICK,
                primitives =
                    listOf(
                        VibrationEffect.Composition.PRIMITIVE_TICK to 1.0f,
                        VibrationEffect.Composition.PRIMITIVE_CLICK to 0.6f,
                    ),
                fallbackDurationMs = 8L,
            )
        }

    private val clickEffect: CombinedVibration? =
        vibrator?.let {
            buildEffect(
                vibrator = it,
                predefinedEffect = VibrationEffect.EFFECT_CLICK,
                primitives = listOf(VibrationEffect.Composition.PRIMITIVE_CLICK to 1.0f),
                fallbackDurationMs = 12L,
            )
        }

    private val longPressEffect: CombinedVibration? =
        vibrator?.let {
            buildEffect(
                vibrator = it,
                predefinedEffect = VibrationEffect.EFFECT_HEAVY_CLICK,
                primitives = listOf(VibrationEffect.Composition.PRIMITIVE_CLICK to 1.0f),
                fallbackDurationMs = 20L,
            )
        }

    private var lastTickUptimeMs = 0L

    fun tick() {
        val effect = tickEffect ?: return
        val now = SystemClock.uptimeMillis()
        if (now - lastTickUptimeMs < MinTickIntervalMs) return
        lastTickUptimeMs = now
        vibrate(effect)
    }

    fun click() {
        clickEffect?.let(::vibrate)
    }

    fun longPress() {
        longPressEffect?.let(::vibrate)
    }

    private fun vibrate(effect: CombinedVibration) {
        val manager = vibratorManager ?: return
        val attributes =
            if (powerManager?.isPowerSaveMode != true &&
                runCatching {
                    Settings.System.getInt(
                        appContext.contentResolver,
                        "haptic_feedback_enabled",
                        1,
                    )
                }.getOrDefault(1) != 0
            ) {
                touchAttributes
            } else {
                alarmAttributes
            }
        runCatching { manager.vibrate(effect, attributes) }
    }

    private fun buildEffect(
        vibrator: Vibrator,
        predefinedEffect: Int,
        primitives: List<Pair<Int, Float>>,
        fallbackDurationMs: Long,
    ): CombinedVibration {
        val supportedPrimitive =
            primitives.firstOrNull { (id, _) -> vibrator.areAllPrimitivesSupported(id) }
        val effect =
            when {
                vibrator.areAllEffectsSupported(predefinedEffect) ==
                    Vibrator.VIBRATION_EFFECT_SUPPORT_YES ->
                    VibrationEffect.createPredefined(predefinedEffect)

                supportedPrimitive != null ->
                    VibrationEffect.startComposition()
                        .addPrimitive(supportedPrimitive.first, supportedPrimitive.second)
                        .compose()

                else ->
                    VibrationEffect.createOneShot(
                        fallbackDurationMs,
                        VibrationEffect.DEFAULT_AMPLITUDE,
                    )
            }
        return CombinedVibration.createParallel(effect)
    }
}
