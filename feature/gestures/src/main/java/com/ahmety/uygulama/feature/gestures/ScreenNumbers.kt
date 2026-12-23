package com.ahmety.uygulama.feature.gestures

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.ahmety.uygulama.feature.gestures.overlay.OverlayStyle

/**
 * Ekranda görünen telefon numaraları ve onlarla Ara / WhatsApp; kısayol
 * panelinde listeleniyor.
 *
 * WhatsApp'ta bir numaraya dokununca WhatsApp kendi aramasını yapıyor;
 * telefonun hattından aramanın yolu yoktu. Son aramalarda kayıtlı olmayan bir
 * numaraya WhatsApp'tan yazmak için de önce numarayı rehbere kaydetmek
 * gerekiyordu. İkisi tek işte birleşiyor: ekrandaki numarayı oku, istenen
 * yoldan aç.
 */
internal object ScreenNumbers {

    /**
     * Ekrandaki numaralar; kısayol çubuğu açılırken de okunuyor (kullanıcı 2026-12-10).
     *
     * Her düğüm alttaki uygulamaya giden, onu bekleyen bir çağrı: ana iş parçacığında
     * çağrılmamalı. Süre dolarsa o ana kadar okunanla yetiniliyor.
     */
    internal fun collect(service: AccessibilityService): List<String> {
        val text = StringBuilder()
        val end = SystemClock.uptimeMillis() + READ_MS
        val roots = runCatching { service.windows }.getOrNull().orEmpty()
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .mapNotNull { runCatching { it.root }.getOrNull() }
            .ifEmpty { listOfNotNull(runCatching { service.rootInActiveWindow }.getOrNull()) }
            .filter { it.packageName?.toString() != service.packageName }
        var visited = 0
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 40 || visited > 1500 || SystemClock.uptimeMillis() > end) return
            visited++
            if (!node.isVisibleToUser) return
            node.text?.let { text.append(it).append('\n') }
            node.contentDescription?.let { text.append(it).append('\n') }
            for (i in 0 until node.childCount) walk(node.getChild(i), depth + 1)
        }
        roots.forEach { walk(it, 0) }
        return find(text.toString())
    }

    /** Metindeki telefon numaraları, ulusal biçimde ("05321234567"), sırayla ve tekrarsız. */
    internal fun find(text: String): List<String> {
        val out = LinkedHashSet<String>()
        text.lineSequence().forEach { line ->
            val found = NUMBER.findAll(line).map { normalize(it.value) }.toList()
            out += found.filterNotNull()
            // Yan yana iki numara ("0212 … - 0532 …") ya da numaranın ardındaki saat tek uzun
            // sayı sanılıp eleniyordu; o satıra bir de Türkiye numarasının tam kalıbıyla bakılıyor.
            if (found.any { it == null }) {
                TR_NUMBER.findAll(line).forEach { match -> normalize(match.value)?.let { out += it } }
            }
        }
        return out.take(MAX)
    }

    /**
     * Türkiye numarası ulusal biçime: "+90 532 123 45 67", "0532 123 45 67",
     * "532 123 4567" → "05321234567". Başka ülkeninki "+" ile kalıyor. Tarih,
     * IBAN gibi numaraya benzemeyenler eleniyor.
     */
    internal fun normalize(raw: String): String? {
        val digits = raw.filter { it.isDigit() }
        return when {
            digits.startsWith("90") && digits.length == 12 && digits[2] in "23458" -> "0" + digits.drop(2)
            digits.startsWith("0") && digits.length == 11 && digits[1] in "23458" -> digits
            digits.length == 10 && digits[0] in "23458" -> "0$digits"
            raw.trim().startsWith("+") && digits.length in 10..15 && !digits.startsWith("90") -> "+$digits"
            else -> null
        }
    }

    /** wa.me'nin istediği biçim: ülke koduyla, artısız. */
    internal fun forWhatsApp(number: String): String =
        if (number.startsWith("+")) number.drop(1) else "90" + number.drop(1)

    /** Okunur yazım: "0532 123 45 67". */
    internal fun pretty(number: String): String =
        if (number.length == 11 && number.startsWith("0")) {
            "${number.substring(0, 4)} ${number.substring(4, 7)} ${number.substring(7, 9)} ${number.substring(9)}"
        } else {
            number
        }

    /** Numarayı arar; arama izni yoksa arama ekranında açar. */
    internal fun dial(service: AccessibilityService, number: String) {
        open(service, callIntent(service, number), "Arama başlatılamadı.")
    }

    /**
     * "Ara" doğrudan arasın, arama uygulamasına atmasın (kullanıcı 2026-12-11).
     * Bunun için CALL_PHONE izni gerekiyor; verilmemişse eski yol: numara
     * yazılı arama ekranı.
     */
    internal fun callIntent(context: android.content.Context, number: String): Intent {
        val direct = context.checkSelfPermission(android.Manifest.permission.CALL_PHONE) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        return Intent(if (direct) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.parse("tel:$number"))
    }

    /** WhatsApp'ta (yoksa tarayıcıda) bu numarayla sohbeti açar. */
    internal fun whatsApp(service: AccessibilityService, number: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/${forWhatsApp(number)}"))
        val installed = runCatching { service.packageManager.getLaunchIntentForPackage(WHATSAPP) != null }.getOrDefault(false)
        if (installed) intent.setPackage(WHATSAPP)
        open(service, intent, "WhatsApp açılamadı.")
    }

    /** Panel kapandıktan sonra çağrılıyor; hata mesajının gideceği kart kalmadığı için kısa bildirim. */
    private fun open(service: AccessibilityService, intent: Intent, failure: String) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { service.startActivity(intent) }.onFailure {
            OverlayStyle.toast(service, failure)
        }
    }

    // Numara adayı: artıyla ya da sıfırla başlayabilen, boşluk/tire/parantezli 10-15 hane.
    // Nokta ve iki nokta yok: "26.11.2026 14:05" gibi tarihler numara sanılıyordu.
    // Satır sonu da yok: alt alta iki numara tek bir uzun numara sanılıp ikisi de kayboluyordu.
    private val NUMBER = Regex("""\+?\(?\d[\d \u00A0()-]{8,18}\d""")

    // Yalnız Türkiye numarası, hane düzeni belli: sonraki sayının başını yutmuyor.
    private val TR_NUMBER = Regex(
        """(?<!\d)(?:\+?90[ \u00A0-]?)?0?\(?[2-58]\d{2}\)?[ \u00A0-]?\d{3}[ \u00A0-]?\d{2}[ \u00A0-]?\d{2}(?!\d)""",
    )
    private const val MAX = 8

    /** Panelin beklediği süreden kısa: ağır sayfada bulunan ilk numaralar yine yetişsin. */
    private const val READ_MS = 300L
    private const val WHATSAPP = "com.whatsapp"
}
