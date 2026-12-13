package com.ahmety.uygulama.launcher

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableIntStateOf
import com.ahmety.uygulama.core.designsystem.MerkezTheme

/**
 * Telefonun ana ekranındaki "Başlatıcı" simgesinin açtığı sayfa. Ayrı
 * görevde çalışıyor (manifest); uygulamanın kendi ekranlarıyla karışmıyor.
 */
class LauncherActivity : ComponentActivity() {

    /** Simgeye yeniden basılınca açık çekmece/arama kapansın, ana sayfa görünsün. */
    private val homeTick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        // Duvar kâğıdı açık da olabilir koyu da; durum çubuğu yazıları
        // beyaz kalsın, çoğu duvar kâğıdında okunuyor.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        LauncherStore.load(this)
        setContent {
            MerkezTheme {
                LauncherScreen(homeTick = homeTick.intValue)
            }
        }
    }

    // Widget'lar yalnız dinlenirken güncelleniyor: ekran görünürken dinle,
    // arka planda sağlayıcıların güncellemesi boşa işlenmesin. Döndüğünde
    // host biriken son hâli kendisi çekiyor.
    override fun onStart() {
        super.onStart()
        LauncherWidgets.startListening(this)
    }

    override fun onStop() {
        LauncherWidgets.stopListening(this)
        super.onStop()
    }

    // Widget kurulum ekranını AppWidgetHost kendisi açıyor (startIntentSenderForResult);
    // sonucu Activity Result API'si değil, bu eski yol taşıyor.
    @Deprecated("AppWidgetHost'un kurulum sonucu yalnız buradan geliyor")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        LauncherWidgets.onActivityResult(this, requestCode, resultCode)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        homeTick.intValue++
    }
}
