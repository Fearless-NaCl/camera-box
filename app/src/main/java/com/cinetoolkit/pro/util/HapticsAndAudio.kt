package com.cinetoolkit.pro.util

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

object HapticsAndAudio {

    // 拨轮与滑块细微刻度机械震动
    fun tick(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    // 按钮与胶囊档位点击机械反馈
    fun click(view: View) {
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            HapticFeedbackConstants.CONTEXT_CLICK
        } else {
            HapticFeedbackConstants.KEYBOARD_TAP
        }
        view.performHapticFeedback(constant)
    }

    // 快门触发、打板闭合、关键操作确认震动
    fun confirm(view: View) {
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        view.performHapticFeedback(constant)
    }

    // B 门倒计时最后 3 秒及结束强震动提醒
    fun vibratePulse(context: Context, durationMs: Long = 90L, amplitude: Int = 220) {
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        if (vibrator?.hasVibrator() == true) {
            val safeAmp = amplitude.coerceIn(1, 255)
            vibrator.vibrate(VibrationEffect.createOneShot(durationMs, safeAmp))
        }
    }

    // 原生 AudioTrack PCM 合成清脆木质场记板打板声（零外部音频资源依赖）
    fun playSlateClapSound() {
        thread(name = "SlateClapAudio") {
            var audioTrack: AudioTrack? = null
            try {
                val sampleRate = 44100
                val durationSec = 0.14
                val numSamples = (sampleRate * durationSec).toInt()
                val pcm = ShortArray(numSamples)
                val rng = Random(42)

                for (i in 0 until numSamples) {
                    val t = i.toDouble() / sampleRate
                    // 极短宽频冲击瞬态 + 双木板高频谐振衰减
                    val impactEnv = exp(-t * 170.0)
                    val bodyEnv = exp(-t * 48.0)
                    val noise = (rng.nextDouble() * 2.0 - 1.0) * impactEnv * 0.85
                    val woodMode1 = sin(2.0 * PI * 960.0 * t) * bodyEnv * 0.45
                    val woodMode2 = sin(2.0 * PI * 2420.0 * t) * exp(-t * 85.0) * 0.40
                    val woodSnap = sin(2.0 * PI * 3950.0 * t) * exp(-t * 140.0) * 0.30

                    val mixed = ((noise + woodMode1 + woodMode2 + woodSnap) * 1.15)
                        .coerceIn(-1.0, 1.0)
                    pcm[i] = (mixed * Short.MAX_VALUE).toInt().toShort()
                }

                val byteCount = numSamples * 2
                audioTrack = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(byteCount)
                    .build()

                audioTrack.write(pcm, 0, numSamples)
                audioTrack.play()
                Thread.sleep(190L)
            } catch (_: Throwable) {
                // 静音或音频通道占用时安全忽略
            } finally {
                runCatching {
                    audioTrack?.stop()
                    audioTrack?.release()
                }
            }
        }
    }
}
