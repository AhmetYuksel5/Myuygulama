package com.ahmety.uygulama.launcher

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.ahmety.uygulama.core.designsystem.MerkezAlertDialog
import com.ahmety.uygulama.core.designsystem.MerkezTextButton

/**
 * "Varsayılan başlatıcı olsun mu" sorusunun hafızası (kullanıcı 2026-12-23): Hayır diyene bir
 * daha sorulmuyor; ama daha önce başlatıcıydık ve telefon ya da başka bir uygulama bunu
 * kapattıysa kendiliğinden yeniden soruluyor.
 */
object HomePrompt {
    private const val PREFS = "baslatici_sorusu"
    private const val K_DECLINED = "hayir"
    private const val K_WAS_HOME = "baslaticiydi"

    fun shouldAsk(isHome: Boolean, declined: Boolean, wasHome: Boolean): Boolean = !isHome && (wasHome || !declined)

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun shouldAsk(context: Context, isHome: Boolean): Boolean {
        val p = prefs(context)
        return shouldAsk(isHome, p.getBoolean(K_DECLINED, false), p.getBoolean(K_WAS_HOME, false))
    }

    /** Şu an başlatıcıyız; ileride kapanırsa eski "Hayır" geçersiz. */
    fun markHome(context: Context) {
        if (!prefs(context).getBoolean(K_WAS_HOME, false)) save(context, declined = false, wasHome = true)
    }

    fun decline(context: Context) = save(context, declined = true, wasHome = false)

    private fun save(context: Context, declined: Boolean, wasHome: Boolean) {
        prefs(context).edit().putBoolean(K_DECLINED, declined).putBoolean(K_WAS_HOME, wasHome).apply()
    }
}

/** Uygulamaya her girişte bakıyor; gerekmiyorsa hiçbir şey çizmiyor. */
@Composable
internal fun DefaultHomePrompt() {
    val context = LocalContext.current
    var ask by remember { mutableStateOf(false) }
    // Evet deyip ayardan seçmeden dönene hemen yeniden sorulmasın; uygulama yeniden açılınca sorulur.
    var answered by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        val isHome = isDefaultHome(context)
        if (isHome) {
            HomePrompt.markHome(context)
            answered = false
        }
        ask = !answered && HomePrompt.shouldAsk(context, isHome)
        onPauseOrDispose { }
    }
    if (!ask) return
    MerkezAlertDialog(
        // Dışarı dokunmak "Hayır" sayılmıyor: yanlışlıkla kapatana bir daha sorulmazdı.
        onDismissRequest = {
            answered = true
            ask = false
        },
        title = { Text("MyUygulama varsayılan başlatıcı olsun mu?") },
        confirmButton = {
            MerkezTextButton(onClick = {
                answered = true
                ask = false
                openHomeSettings(context)
            }) { Text("Evet") }
        },
        dismissButton = {
            MerkezTextButton(onClick = {
                ask = false
                HomePrompt.decline(context)
            }) { Text("Hayır") }
        },
    )
}
