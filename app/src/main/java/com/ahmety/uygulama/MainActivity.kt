package com.ahmety.uygulama

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ahmety.uygulama.core.designsystem.MerkezDeepLink
import com.ahmety.uygulama.core.designsystem.MerkezTheme
import com.ahmety.uygulama.ui.MerkezApp
import com.ahmety.uygulama.ui.update.UpdateChecker
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var updateChecker: UpdateChecker

    /**
     * Overlay, bildirim, widget ya da TextAction'ın açmak istediği sayfa.
     * Etkinlik singleTask: uygulama açıkken gelen bağlantı yeni bir kopya
     * açmıyor, onNewIntent ile buraya düşüyor; durum olarak tutuluyor ki
     * MerkezApp o anda hangi sayfadaysa oradan gitsin.
     */
    private var deepLinkRoute by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        // Üç düğmeli gezinmede sistem, düğmelerin arkasına kendi beyaz perdesini çekiyor;
        // alt çubuk iki ayrı renkte bitiyordu. Çubuğun kendi rengi oraya kadar uzanıyor.
        window.isNavigationBarContrastEnforced = false
        super.onCreate(savedInstanceState)
        // Döndürme gibi yeniden kurulumlarda aynı bağlantı ikinci kez işlenmesin.
        if (savedInstanceState == null) readRoute(intent)
        setContent {
            MerkezTheme {
                MerkezApp(
                    deepLinkRoute = deepLinkRoute,
                    onDeepLinkConsumed = { deepLinkRoute = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readRoute(intent)
    }

    private fun readRoute(intent: Intent?) {
        val route = intent?.getStringExtra(MerkezDeepLink.EXTRA_ROUTE) ?: return
        deepLinkRoute = route
        // Ek okundu; sonradan aynı niyetle yeniden oluşturulunca tekrar gitmesin.
        intent.removeExtra(MerkezDeepLink.EXTRA_ROUTE)
    }

    // Uygulamadan çıkılınca, sormadan kurulabiliyorsa yeni sürüm arka planda
    // iner ve kurulur. Kullanırken değil: kurulum süreci kapatıyor.
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) updateChecker.updateInBackground()
    }
}
