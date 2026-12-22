package com.ahmety.uygulama.launcher

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/**
 * Simge için galeriden resim seçen görünmez ara ekran. Başlatıcı varsayılan
 * ana ekran olunca sonuç bekleyen galeri doğrudan ondan açıldığında MagicOS'ta
 * galeri donuyordu (kullanıcı 2026-12-14): ana ekran türündeki pencere sonuç
 * bekleyen başka bir ekranı kendi görevinde tutamıyor. Bu ekran kendi
 * görevinde açılıyor, resmi kaydedip kapanıyor.
 */
class LauncherIconPickActivity : ComponentActivity() {

    private val picker = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val pkg = intent.getStringExtra(EXTRA_PKG)
        if (uri == null || pkg == null) {
            finish()
            return@registerForActivityResult
        }
        lifecycleScope.launch {
            val icon = LauncherIconFiles.save(this@LauncherIconPickActivity, pkg, uri)
            if (icon != null) {
                val old = LauncherStore.customIcons.value[pkg]
                LauncherStore.setCustomIcon(pkg, icon)
                if (old != icon) LauncherIconFiles.deleteUnused(this@LauncherIconPickActivity, old)
            } else {
                Toast.makeText(this@LauncherIconPickActivity, "Resim alınamadı", Toast.LENGTH_SHORT).show()
            }
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Süreç seçici açıkken öldürülmüş olabilir; kayıt yüklü olsun.
        LauncherStore.load(this)
        // Döndürmede yeniden açılmasın: seçici zaten açık.
        if (savedInstanceState == null) {
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
    }

    companion object {
        private const val EXTRA_PKG = "pkg"

        fun open(context: Context, pkg: String) {
            context.startActivity(
                Intent(context, LauncherIconPickActivity::class.java)
                    .putExtra(EXTRA_PKG, pkg)
                    // Galeri açıkken Ana tuşuna basıldıysa eski görev duruyor ve yalnız öne geliyordu:
                    // seçilen resim önceki uygulamaya gidiyordu.
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            )
        }
    }
}
