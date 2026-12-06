package com.ahmety.uygulama.feature.gestures

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Jest algılandığında verilen dokunsal geri bildirim.
 *
 * Güç ayarı hem genliği hem süreyi değiştiriyor; genlik kontrolü olmayan
 * motorlarda (eski/ucuz cihazlar) genlik yok sayılır, süre farkı yine hissedilir.
 */
object GestureFeedback {

    fun vibrate(context: Context, settings: GestureSettings) {
        if (!settings.vibrateEnabled) return

        val vibrator = resolveVibrator(context) ?: return
        val (durationMs, amplitude) = when (settings.vibrateStrength) {
            0 -> 12L to 70
            2 -> 45L to 255
            else -> 25L to 150
        }

        val effect = if (vibrator.hasAmplitudeControl()) {
            VibrationEffect.createOneShot(durationMs, amplitude)
        } else {
            VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE)
        }
        runCatching { vibrator.vibrate(effect) }
    }

    /**
     * Jest onaylandığında hafif, kısa bir "bip" sesi. Ayardan kapalıysa sessiz.
     *
     * Tek bir paylaşılan [ToneGenerator] kullanıyoruz: her jestte yenisini
     * yaratıp bırakmak, `startTone` istisna attığında native kaynağı kalıcı
     * sızdırıyordu. Ses akışı olarak müzik değil sistem akışı seçildi; aksi
     * hâlde kulaklıkla müzik dinlerken her jestte müziğin sesi kısılıyordu.
     */
    @Volatile
    private var tone: ToneGenerator? = null

    /** Üretecin hangi ses seviyesiyle kurulduğu; seviye değişince yenilenmeli. */
    @Volatile
    private var toneVolume = -1

    fun beep(settings: GestureSettings) {
        if (!settings.soundEnabled) return
        val volume = settings.soundVolume

        // ToneGenerator ses seviyesini yalnızca kuruluşta alıyor; kullanıcı
        // seviyeyi değiştirdiyse üreteci yeniden kuruyoruz.
        if (tone != null && toneVolume != volume) releaseTone()

        val generator = tone ?: runCatching {
            ToneGenerator(AudioManager.STREAM_SYSTEM, volume)
        }.getOrNull()?.also {
            tone = it
            toneVolume = volume
        } ?: return

        val ok = runCatching {
            generator.startTone(ToneGenerator.TONE_PROP_BEEP, BEEP_DURATION_MS)
        }.isSuccess
        if (!ok) releaseTone()
    }

    /** Servis kapanırken native kaynağı bırak. */
    fun releaseTone() {
        val current = tone ?: return
        tone = null
        toneVolume = -1
        runCatching { current.release() }
    }

    /** Ayardan bağımsız kısa titreşim (Quick Cursor gibi kendi geri bildirimi olanlar için). */
    fun vibrateOnce(context: Context, durationMs: Long) {
        val vibrator = resolveVibrator(context) ?: return
        val effect = VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE)
        runCatching { vibrator.vibrate(effect) }
    }

    /**
     * Çok hafif "tık": uygulama kapatılınca (kullanıcı 2026-12-06). Hazır
     * sistem etkisi motorun en yumuşak vuruşunu veriyor; yoksa kısa ve
     * düşük genlikli tek vuruş.
     */
    fun tick(context: Context) {
        val vibrator = resolveVibrator(context) ?: return
        val effect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
        } else if (vibrator.hasAmplitudeControl()) {
            VibrationEffect.createOneShot(12L, 60)
        } else {
            VibrationEffect.createOneShot(10L, VibrationEffect.DEFAULT_AMPLITUDE)
        }
        runCatching { vibrator.vibrate(effect) }
    }

    private fun resolveVibrator(context: Context): Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)
                ?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }?.takeIf { it.hasVibrator() }

    private const val BEEP_DURATION_MS = 90
}
