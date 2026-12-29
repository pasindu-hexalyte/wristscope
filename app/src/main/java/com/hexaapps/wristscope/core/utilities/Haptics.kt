package com.hexaapps.wristscope.core.utilities

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

class Haptics(context: Context, private val allowed: () -> Boolean) {
    private val vibrator: Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            context.getSystemService(Vibrator::class.java)
        }

    fun confirm() = play(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
    fun alert() = play(VibrationEffect.createWaveform(longArrayOf(0, 200, 120, 200), -1))

    private fun play(effect: VibrationEffect) {
        if (allowed() && vibrator?.hasVibrator() == true) vibrator.vibrate(effect)
    }
}
