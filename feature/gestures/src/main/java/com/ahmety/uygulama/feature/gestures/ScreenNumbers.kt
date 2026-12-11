package com.ahmety.uygulama.feature.gestures

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import com.ahmety.uygulama.core.designsystem.R
import com.ahmety.uygulama.feature.gestures.overlay.OverlayStyle

/**
 * "Numaralar" kısayolu: ekranda görünen telefon numaraları ve her biri için
 * Ara / WhatsApp / WA Business.
 *
 * WhatsApp'ta bir numaraya dokununca WhatsApp kendi aramasını yapıyor;
 * telefonun hattından aramanın yolu yoktu. Son aramalarda kayıtlı olmayan bir
 * numaraya WhatsApp'tan yazmak için de önce numarayı rehbere kaydetmek
 * gerekiyordu. İkisi tek işte birleşiyor: ekrandaki numarayı oku, istenen
 * yoldan aç. Ara, telefonun kendi arama ekranını numarayla açıyor; arama
 * tuşuna kullanıcı basıyor (yanlışlıkla arama olmasın).
 */
internal object ScreenNumbers {

    private var root: View? = null
    private var rootCard: View? = null

    fun open(service: AccessibilityService) {
        close(service, animated = false)
        val numbers = collect(service)
        if (numbers.isEmpty()) {
            // Kart açılmadı; söylenecek yer yok, kısa bildirim.
            OverlayStyle.toast(service, "Ekranda telefon numarası bulunamadı.")
            return
        }
        show(service, numbers)
    }

    /**
     * Kartı kapatır. Dışarı dokunuş ve geri tuşu aynı anda gelebildiği için
     * birden çok çağrı zararsız olmalı. [animated] false iken (yeni kart
     * açılırken) hemen kalkar ki eskisiyle üst üste binmesin.
     */
    private fun close(service: AccessibilityService, animated: Boolean = true) {
        val view = root ?: return
        val card = rootCard
        root = null
        rootCard = null
        val remove = { runCatching { service.getSystemService(WindowManager::class.java)?.removeView(view) }; Unit }
        if (!animated || card == null) remove() else OverlayStyle.animateOut(card, OverlayStyle.Position.BOTTOM, remove)
    }

    // ---- Numaraları bulma ----

    /** Ekrandaki numaralar; kısayol çubuğu açılırken de okunuyor (kullanıcı 2026-12-10). */
    internal fun collect(service: AccessibilityService): List<String> {
        val text = StringBuilder()
        val roots = runCatching { service.windows }.getOrNull().orEmpty()
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .mapNotNull { runCatching { it.root }.getOrNull() }
            .filter { it.packageName?.toString() != service.packageName }
            .ifEmpty { listOfNotNull(runCatching { service.rootInActiveWindow }.getOrNull()) }
        var visited = 0
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 40 || visited > 1500) return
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
        NUMBER.findAll(text).forEach { match ->
            normalize(match.value)?.let { out += it }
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

    // ---- Kart ----

    private fun show(service: AccessibilityService, numbers: List<String>) {
        val manager = service.getSystemService(WindowManager::class.java) ?: return
        // Etkileşimli kart: telefonun açık/koyu temasını izler (DESIGN §5).
        val p = OverlayStyle.palette(service)
        fun dp(v: Int) = OverlayStyle.dp(service, v)

        // Geri tuşu, ✕ ve kartın dışına dokunuş kapatır.
        val frame = OverlayStyle.dismissibleWindow(service, { close(service) })
        val card = OverlayStyle.card(service, p)
        val header = OverlayStyle.header(
            service,
            p,
            "Ekrandaki numaralar",
            onClose = { close(service) },
            dragHandle = true,
        )
        card.addView(header)

        val business = runCatching {
            service.packageManager.getLaunchIntentForPackage(BUSINESS) != null
        }.getOrDefault(false)
        val list = LinearLayout(service).apply { orientation = LinearLayout.VERTICAL }
        numbers.forEachIndexed { index, number ->
            if (index > 0) {
                // Numaralar arası ince çizgi: hangi düğmenin hangi numaraya ait olduğu karışmasın.
                list.addView(
                    View(service).apply {
                        setBackgroundColor(p.stroke)
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxOf(1, dp(1))).apply {
                        topMargin = dp(OverlayStyle.Space.SM)
                        bottomMargin = dp(OverlayStyle.Space.XS)
                    },
                )
            }
            val spoken = pretty(number)
            list.addView(
                OverlayStyle.text(service, p, OverlayStyle.TextRole.BODY_LARGE, spoken).apply {
                    // Rakamlar eş genişlikte: alt alta numaralar hizalı okunsun.
                    fontFeatureSettings = "tnum"
                    setPadding(0, dp(OverlayStyle.Space.XS), 0, dp(OverlayStyle.Space.XS))
                },
            )
            val row = OverlayStyle.wrapRow(service)
            row.addView(
                OverlayStyle.button(service, p, "Ara", OverlayStyle.Tone.CALL, icon = R.drawable.mz_ic_phone) {
                    close(service)
                    open(service, Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")), "Arama başlatılamadı.")
                }.apply { contentDescription = "$spoken numarasını ara" },
            )
            row.addView(
                OverlayStyle.button(service, p, "WhatsApp", OverlayStyle.Tone.NEUTRAL, icon = R.drawable.mz_ic_chat) {
                    close(service)
                    openWhatsApp(service, number, WHATSAPP)
                }.apply { contentDescription = "$spoken numarasına WhatsApp'tan yaz" },
            )
            if (business) {
                row.addView(
                    OverlayStyle.button(service, p, "WA Business", OverlayStyle.Tone.NEUTRAL, icon = R.drawable.mz_ic_chat) {
                        close(service)
                        openWhatsApp(service, number, BUSINESS)
                    }.apply { contentDescription = "$spoken numarasına WhatsApp Business'tan yaz" },
                )
            }
            list.addView(row)
        }
        val maxHeight = (service.resources.displayMetrics.heightPixels * 0.5f).toInt()
        card.addView(
            object : ScrollView(service) {
                override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                    super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST))
                }
            }.apply {
                isVerticalScrollBarEnabled = false
                addView(list)
            },
        )
        frame.addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // Başparmak hizası: ekranın altı (DESIGN §5 yerleşim tablosu).
        val params = OverlayStyle.layoutParams(service, OverlayStyle.Position.BOTTOM, focusable = true)
        runCatching {
            manager.addView(frame, params)
            root = frame
            rootCard = card
            header.setOnTouchListener(OverlayStyle.dragHandler(manager, frame, params))
            OverlayStyle.animateIn(card, OverlayStyle.Position.BOTTOM)
        }
        QuickCursorService.raise()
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
    internal fun whatsApp(service: AccessibilityService, number: String) = openWhatsApp(service, number, WHATSAPP)

    private fun openWhatsApp(service: AccessibilityService, number: String, pkg: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/${forWhatsApp(number)}"))
        val installed = runCatching { service.packageManager.getLaunchIntentForPackage(pkg) != null }.getOrDefault(false)
        if (installed) intent.setPackage(pkg)
        open(service, intent, "WhatsApp açılamadı.")
    }

    /** Kart kapandıktan sonra çağrılıyor; hata mesajının gideceği kart kalmadığı için kısa bildirim. */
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
    private const val MAX = 8
    private const val WHATSAPP = "com.whatsapp"
    private const val BUSINESS = "com.whatsapp.w4b"
}
