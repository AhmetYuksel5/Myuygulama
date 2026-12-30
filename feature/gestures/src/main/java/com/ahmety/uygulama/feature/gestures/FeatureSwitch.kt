package com.ahmety.uygulama.feature.gestures

import android.content.Context

/**
 * Kendi ayarında açma anahtarı olmayan özelliklerin anahtarı; Araçlar sayfasından ve özelliğin
 * kendi sayfasından değişiyor (kullanıcı 2026-12-30: "her birini aktif eden toggle olsun").
 */
enum class FeatureSwitch(private val key: String) {
    ASK_SCREEN("ekrana_sor"),
    LAST_APP("onceki_uygulama"),
    CURSOR("fare_imleci"),
    NOTIFICATIONS("bildirim_engelleyici");

    fun isOn(context: Context): Boolean = prefs(context).getBoolean(key, true)

    fun set(context: Context, on: Boolean) = prefs(context).edit().putBoolean(key, on).apply()

    private fun prefs(context: Context) =
        (context.applicationContext ?: context).getSharedPreferences("merkez_ozellik_anahtarlari", Context.MODE_PRIVATE)
}
