package com.yesiltemizlik.panelw

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Message
import android.provider.MediaStore
import android.util.Base64
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.File

/**
 * Paneli kendi penceresinde açar. Açılış: sistem logosu, sayfa ilk kez çizilene kadar (en çok 8 sn) ekranda kalır;
 * sonra doğrudan panel görünür — Chrome'a geçiş, adres çubuğu, ikinci dokunuş yok.
 *
 * Köprü (`PTAndroid`): WebView'da Web Share ve blob indirme yok. Sayfa başlamadan önce eklenen küçük betik
 * `navigator.share` / `navigator.canShare`'i ve `<a download href="blob:…">` tıklamasını buraya yönlendirir.
 */
class MainActivity : ComponentActivity() {

    companion object {
        const val PANEL = "https://panel.yesiltemizlik.com/"
        const val PANEL_HOST = "panel.yesiltemizlik.com"
        // Panelin kendi içinde açılması gereken (giriş / reCAPTCHA / Firebase) adresler; geri kalan her şey
        // ilgili uygulamada (WhatsApp, telefon, harita, tarayıcı) açılır.
        val ICERIDE = listOf(
            PANEL_HOST, "personel-takip-917cc.firebaseapp.com", "www.google.com", "www.gstatic.com",
            "recaptcha.google.com", "www.recaptcha.net"
        )
        const val UA_EK = " YTPanelApp/1"
    }

    private lateinit var web: WebView
    private var hazir = false
    private var dosyaCb: ValueCallback<Array<Uri>>? = null
    private var konumIzinBekleyen: Pair<String, GeolocationPermissions.Callback>? = null

    private val dosyaSec = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val cb = dosyaCb ?: return@registerForActivityResult
        dosyaCb = null
        val data = r.data
        val sonuc: Array<Uri>? = if (r.resultCode != RESULT_OK || data == null) null else {
            val c = data.clipData
            if (c != null) Array(c.itemCount) { c.getItemAt(it).uri } else data.data?.let { arrayOf(it) }
        }
        cb.onReceiveValue(sonuc)
    }

    private val konumIzni = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { m ->
        val b = konumIzinBekleyen ?: return@registerForActivityResult
        konumIzinBekleyen = null
        b.second.invoke(b.first, m.values.any { it }, false)
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        val acilis = installSplashScreen()
        super.onCreate(savedInstanceState)
        val t0 = System.currentTimeMillis()
        acilis.setKeepOnScreenCondition { !hazir && System.currentTimeMillis() - t0 < 8000 }

        web = WebView(this)
        web.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        web.setBackgroundColor(ContextCompat.getColor(this, R.color.zemin))
        // WebView kendi iç boşluğunu (padding) içeriğe uygulamaz → boşluk sarmalayıcı kaba verilir.
        val kap = FrameLayout(this)
        kap.setBackgroundColor(ContextCompat.getColor(this, R.color.zemin))
        kap.addView(web)
        setContentView(kap)
        // ÇENTİK PAYI (kullanıcı 2026-12-05: "en üstte çentik payı bırakmamış, üst üste geliyorlar"): targetSdk 35'te
        // Android 15 pencereyi kenardan kenara çizer, sayfa saat/pil çubuğunun ve alt gezinme çubuğunun ALTINA girer.
        // Sistem çubukları + çentik kadar iç boşluk verilir; klavye açıkken alt boşluk klavye yüksekliği olur
        // (kenardan kenara modda adjustResize çalışmaz, giriş kutusu klavyenin altında kalırdı).
        ViewCompat.setOnApplyWindowInsetsListener(kap) { v, ins ->
            val s = ins.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val k = ins.getInsets(WindowInsetsCompat.Type.ime())
            v.setPadding(s.left, s.top, s.right, maxOf(s.bottom, k.bottom))
            WindowInsetsCompat.CONSUMED
        }

        with(web.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true
            setGeolocationEnabled(true)
            allowFileAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            userAgentString = userAgentString + UA_EK
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)

        web.addJavascriptInterface(Kopru(), "PTAndroid")
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(web, KOPRU_JS, setOf("https://$PANEL_HOST"))
        }

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean =
                disariAc(req.url, view)

            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                // Belge başı betiği desteklenmeyen eski WebView'larda köprüyü en erken burada kur.
                if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) view.evaluateJavascript(KOPRU_JS, null)
            }

            override fun onPageCommitVisible(view: WebView, url: String?) { hazir = true }
            override fun onPageFinished(view: WebView, url: String?) {
                hazir = true
                if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) view.evaluateJavascript(KOPRU_JS, null)
                CookieManager.getInstance().flush()
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(view: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
                dosyaCb?.onReceiveValue(null)
                dosyaCb = cb
                // accept süzgeci UYGULANMAZ (panel kuralı: "dosya girişinde accept süzgeci yok")
                val secici = Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, p.mode == FileChooserParams.MODE_OPEN_MULTIPLE)
                }
                return try { dosyaSec.launch(Intent.createChooser(secici, "Dosya seç")); true }
                catch (e: ActivityNotFoundException) { dosyaCb = null; false }
            }

            // window.open → aynı site ise aynı pencerede, değilse ilgili uygulamada
            override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
                val gecici = WebView(this@MainActivity)
                var bitti = false
                fun yonlendir(v: WebView, u: Uri) {
                    if (bitti || u.toString() == "about:blank") return
                    bitti = true
                    if (u.host == PANEL_HOST) web.loadUrl(u.toString()) else disariAc(u, web, zorla = true)
                    v.stopLoading(); v.post { v.destroy() }
                }
                gecici.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(v: WebView, req: WebResourceRequest): Boolean { yonlendir(v, req.url); return true }
                    override fun onPageStarted(v: WebView, url: String?, favicon: android.graphics.Bitmap?) { if (url != null) yonlendir(v, Uri.parse(url)) }
                }
                (resultMsg.obj as WebView.WebViewTransport).webView = gecici
                resultMsg.sendToTarget()
                return true
            }

            override fun onGeolocationPermissionsShowPrompt(origin: String, cb: GeolocationPermissions.Callback) {
                val izinli = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                    ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                if (izinli) cb.invoke(origin, true, false)
                else { konumIzinBekleyen = origin to cb; konumIzni.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }
            }

            override fun onPermissionRequest(request: PermissionRequest) {
                if (request.origin?.host == PANEL_HOST) request.grant(request.resources) else request.deny()
            }
        }

        // Sunucudan gelen gerçek dosya indirmeleri (blob değil) → İndirilenler
        web.setDownloadListener { url, _, cd, mime, _ ->
            try {
                val ad = URLUtil.guessFileName(url, cd, mime)
                val dm = getSystemService(DOWNLOAD_SERVICE) as android.app.DownloadManager
                val r = android.app.DownloadManager.Request(Uri.parse(url))
                    .setMimeType(mime).setTitle(ad)
                    .addRequestHeader("Cookie", CookieManager.getInstance().getCookie(url) ?: "")
                    .setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, ad)
                dm.enqueue(r)
                Toast.makeText(this, "İndiriliyor: $ad", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) { disariAc(Uri.parse(url), web, zorla = true) }
        }

        // Geri tuşu: önce sayfanın kendi geri işleyişi (açık pencereyi kapatır), sayfa geçmişi bitince uygulama kapanır.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (web.canGoBack()) web.goBack() else finish()
            }
        })

        if (savedInstanceState != null) web.restoreState(savedInstanceState)
        else web.loadUrl(intent?.data?.takeIf { it.host == PANEL_HOST }?.toString() ?: PANEL)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    override fun onPause() { super.onPause(); CookieManager.getInstance().flush() }

    /** true = WebView yüklemesin (dışarıda açıldı). */
    private fun disariAc(u: Uri, view: WebView, zorla: Boolean = false): Boolean {
        val sema = (u.scheme ?: "").lowercase()
        if (!zorla && (sema == "http" || sema == "https") && ICERIDE.any { u.host == it || (u.host ?: "").endsWith(".$it") }) return false
        if (sema == "about" || sema == "javascript" || sema == "blob" || sema == "data") return false
        return try {
            val i = if (sema == "intent") Intent.parseUri(u.toString(), Intent.URI_INTENT_SCHEME)
                    else Intent(Intent.ACTION_VIEW, u)
            i.addCategory(Intent.CATEGORY_BROWSABLE)
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i); true
        } catch (e: Exception) {
            if (sema == "intent") {
                val yedek = try { Intent.parseUri(u.toString(), Intent.URI_INTENT_SCHEME).getStringExtra("browser_fallback_url") } catch (_: Exception) { null }
                if (yedek != null) { view.loadUrl(yedek); return true }
            }
            Toast.makeText(this, "Açacak uygulama bulunamadı", Toast.LENGTH_SHORT).show(); true
        }
    }

    private fun dosyaYaz(ad: String, b64: String): File {
        val klasor = File(cacheDir, "paylas").apply { mkdirs() }
        klasor.listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 3600_000) it.delete() }
        val f = File(klasor, ad.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "dosya" })
        f.writeBytes(Base64.decode(b64, Base64.DEFAULT))
        return f
    }

    inner class Kopru {
        /** Web Share yerine: dosyalar (ad|mime|base64 JSON) + metin → Android paylaşım sayfası. */
        @JavascriptInterface
        fun paylas(dosyalarJson: String, metin: String?, baslik: String?) {
            runOnUiThread {
                try {
                    val arr = org.json.JSONArray(dosyalarJson)
                    val uris = ArrayList<Uri>()
                    var mime = "*/*"
                    for (k in 0 until arr.length()) {
                        val o = arr.getJSONObject(k)
                        val f = dosyaYaz(o.optString("ad", "dosya"), o.getString("b64"))
                        uris.add(FileProvider.getUriForFile(this@MainActivity, "com.yesiltemizlik.panelw.dosya", f))
                        mime = if (k == 0) o.optString("mime", "*/*") else if (mime == o.optString("mime")) mime else "*/*"
                    }
                    val i = when {
                        uris.size > 1 -> Intent(Intent.ACTION_SEND_MULTIPLE).apply { type = mime; putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris) }
                        uris.size == 1 -> Intent(Intent.ACTION_SEND).apply { type = mime; putExtra(Intent.EXTRA_STREAM, uris[0]) }
                        else -> Intent(Intent.ACTION_SEND).apply { type = "text/plain" }
                    }
                    if (!metin.isNullOrBlank()) i.putExtra(Intent.EXTRA_TEXT, metin)
                    if (!baslik.isNullOrBlank()) i.putExtra(Intent.EXTRA_SUBJECT, baslik)
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    startActivity(Intent.createChooser(i, baslik ?: "Paylaş"))
                } catch (e: Exception) {
                    Toast.makeText(this@MainActivity, "Paylaşılamadı", Toast.LENGTH_SHORT).show()
                }
            }
        }

        /** blob:/data: indirmesi → İndirilenler klasörü. */
        @JavascriptInterface
        fun kaydet(ad: String, mime: String?, b64: String) {
            runOnUiThread {
                try {
                    val bayt = Base64.decode(b64, Base64.DEFAULT)
                    val tur = if (mime.isNullOrBlank()) "application/octet-stream" else mime
                    if (Build.VERSION.SDK_INT >= 29) {
                        val cv = ContentValues().apply {
                            put(MediaStore.Downloads.DISPLAY_NAME, ad)
                            put(MediaStore.Downloads.MIME_TYPE, tur)
                            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                        }
                        val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv) ?: throw IllegalStateException()
                        contentResolver.openOutputStream(uri)?.use { it.write(bayt) }
                        Toast.makeText(this@MainActivity, "İndirilenler'e kaydedildi: $ad", Toast.LENGTH_SHORT).show()
                        try {
                            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, tur).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                        } catch (_: Exception) {}
                    } else {
                        val f = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), ad)
                        f.writeBytes(bayt)
                        Toast.makeText(this@MainActivity, "İndirilenler'e kaydedildi: $ad", Toast.LENGTH_SHORT).show()
                    }
                } catch (e: Exception) {
                    Toast.makeText(this@MainActivity, "Kaydedilemedi", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}

/** Sayfa betiklerinden ÖNCE çalışır: Web Share + blob indirme köprüsü. */
private const val KOPRU_JS = """
(function(){
  if(window.__ptKopru||!window.PTAndroid)return;window.__ptKopru=1;
  function b64(blob){return new Promise(function(ok,no){var r=new FileReader();r.onload=function(){var s=String(r.result||"");ok(s.slice(s.indexOf(",")+1));};r.onerror=no;r.readAsDataURL(blob);});}
  try{
    navigator.canShare=function(d){return !!d;};
    navigator.share=function(d){d=d||{};var fs=[].slice.call(d.files||[]);
      return Promise.all(fs.map(function(f){return b64(f).then(function(x){return {ad:f.name||"dosya",mime:f.type||"",b64:x};});}))
        .then(function(l){var t=[d.text,d.url].filter(Boolean).join("\n");PTAndroid.paylas(JSON.stringify(l),t,d.title||"");});};
  }catch(e){}
  function indir(a){var h=a.getAttribute("href")||"";if(!a.hasAttribute("download")||!/^(blob:|data:)/.test(h))return false;
    var ad=a.getAttribute("download")||"dosya";
    fetch(h).then(function(r){return r.blob();}).then(function(bl){return b64(bl).then(function(x){PTAndroid.kaydet(ad,bl.type||"",x);});});
    return true;}
  // panel indirme bağlantısını tıkladıktan hemen sonra blob adresini siler — okuyabilmek için silme 1 dk gecikir
  try{var rv=URL.revokeObjectURL;URL.revokeObjectURL=function(u){setTimeout(function(){try{rv.call(URL,u);}catch(e){}},60000);};}catch(e){}
  var asil=HTMLAnchorElement.prototype.click;
  HTMLAnchorElement.prototype.click=function(){if(indir(this))return;return asil.apply(this,arguments);};
  document.addEventListener("click",function(e){var a=e.target&&e.target.closest?e.target.closest("a[download]"):null;if(a&&indir(a)){e.preventDefault();e.stopPropagation();}},true);
})();
"""
