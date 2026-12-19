package com.example.utils

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Provides vibration and loud repeated alert sounds for the 3h 15m exam warning
 * and subtle haptics for OMR locking and scanner capture.
 */
object AlertFeedbackUtils {

    private fun getVibrator(context: Context): Vibrator? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val mgr = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                mgr.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
        }.getOrNull()
    }

    fun vibrateQuickTap(context: Context) {
        runCatching {
            val vib = getVibrator(context) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createOneShot(35L, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(35L)
            }
        }
    }

    fun triggerTimeUpPulse(context: Context) {
        runCatching {
            val vib = getVibrator(context)
            if (vib != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vib.vibrate(
                        VibrationEffect.createWaveform(longArrayOf(0L, 450L, 180L, 450L), -1)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    vib.vibrate(longArrayOf(0L, 450L, 180L, 450L), -1)
                }
            }
        }
        runCatching {
            val tone = ToneGenerator(AudioManager.STREAM_ALARM, 95)
            tone.startTone(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK, 600)
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                runCatching { tone.release() }
            }, 850L)
        }
    }
}
