package com.example.ui.feedback

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

class ClickWheelFeedback(context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    @Suppress("DEPRECATION")
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    fun wheelTick(hapticsEnabled: Boolean, soundEnabled: Boolean) {
        if (hapticsEnabled) {
            runCatching {
                val v = vibrator ?: return@runCatching
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v.vibrate(VibrationEffect.createOneShot(10L, 90))
                } else {
                    @Suppress("DEPRECATION")
                    v.vibrate(10L)
                }
            }
        }
        if (soundEnabled) {
            runCatching {
                audioManager?.playSoundEffect(AudioManager.FX_KEY_CLICK, 0.35f)
            }
        }
    }

    fun buttonClick(hapticsEnabled: Boolean, soundEnabled: Boolean) {
        if (hapticsEnabled) {
            runCatching {
                val v = vibrator ?: return@runCatching
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v.vibrate(VibrationEffect.createOneShot(18L, 160))
                } else {
                    @Suppress("DEPRECATION")
                    v.vibrate(18L)
                }
            }
        }
        if (soundEnabled) {
            runCatching {
                audioManager?.playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD, 0.5f)
            }
        }
    }
}
