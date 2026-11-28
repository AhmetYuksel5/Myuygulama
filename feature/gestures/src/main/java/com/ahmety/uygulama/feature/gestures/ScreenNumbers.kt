package com.ahmety.uygulama.feature.gestures

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * "Numaralar" kısayolu: ekranda görünen telefon numaraları ve her biri için
 * Ara / WhatsApp / Business.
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

    fun open(service: AccessibilityService) {
        close(service)
        val numbers = collect(service)
        if (numbers.isEmpty()) {
            Toast.makeText(service, "Ekranda telefon numarası bulunamadı.", Toast.LENGTH_SHORT).show()
            return
        }
        show(service, numbers)
    }

    private fun close(service: AccessibilityService) {
        val view = root ?: return
        root = null
        runCatching { service.getSystemService(WindowManager::class.java)?.removeView(view) }
    }

    // ---- Numaraları bulma ----

    private fun collect(service: AccessibilityService): List<String> {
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
        val d = service.resources.displayMetrics.density
        fun dp(v: Float) = (v * d).toInt()

        val frame = object : FrameLayout(service) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    close(service)
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }
        frame.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) close(service)
            false
        }
        val card = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = 20f * d
                setColor(CARD_BG)
                setStroke(dp(1f), 0x33FFFFFF)
            }
            elevation = 12f * d
            setPadding(dp(16f), dp(14f), dp(16f), dp(10f))
        }
        card.addView(
            TextView(service).apply {
                text = "Ekrandaki numaralar"
                setTextColor(Color.WHITE)
                textSize = 16f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(0, 0, 0, dp(8f))
            },
        )
        val business = runCatching {
            service.packageManager.getLaunchIntentForPackage(BUSINESS) != null
        }.getOrDefault(false)
        val list = LinearLayout(service).apply { orientation = LinearLayout.VERTICAL }
        numbers.forEach { number ->
            list.addView(
                TextView(service).apply {
                    text = pretty(number)
                    setTextColor(Color.WHITE)
                    textSize = 17f
                    setPadding(0, dp(6f), 0, dp(4f))
                },
            )
            val row = LinearLayout(service).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 0, 0, dp(8f))
            }
            row.addView(button(service, d, "Ara", ACCENT_CALL) {
                close(service)
                open(service, Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")))
            })
            row.addView(button(service, d, "WhatsApp", ACCENT_WA) {
                close(service)
                openWhatsApp(service, number, WHATSAPP)
            })
            if (business) {
                row.addView(button(service, d, "Business", ACCENT_WA) {
                    close(service)
                    openWhatsApp(service, number, BUSINESS)
                })
            }
            list.addView(row)
        }
        val maxHeight = (service.resources.displayMetrics.heightPixels * 0.5f).toInt()
        card.addView(
            object : ScrollView(service) {
                override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                    super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST))
                }
            }.apply { addView(list) },
        )
        val width = minOf(service.resources.displayMetrics.widthPixels - dp(24f), dp(520f))
        frame.addView(card, FrameLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))

        val params = WindowManager.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT,
        ).apply {
            // Başparmak hizası: ekranın alt kısmı.
            gravity = Gravity.BOTTOM
            y = dp(96f)
        }
        runCatching {
            manager.addView(frame, params)
            root = frame
        }
        QuickCursorService.raise()
    }

    private fun button(context: Context, d: Float, label: String, color: Int, onClick: () -> Unit) =
        TextView(context).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            minHeight = (40 * d).toInt()
            setPadding((16 * d).toInt(), 0, (16 * d).toInt(), 0)
            background = GradientDrawable().apply {
                cornerRadius = 20f * d
                setColor(color)
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { marginEnd = (8 * d).toInt() }
            isClickable = true
            setOnClickListener { onClick() }
        }

    private fun openWhatsApp(service: AccessibilityService, number: String, pkg: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/${forWhatsApp(number)}"))
        val installed = runCatching { service.packageManager.getLaunchIntentForPackage(pkg) != null }.getOrDefault(false)
        if (installed) intent.setPackage(pkg)
        open(service, intent)
    }

    private fun open(service: AccessibilityService, intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { service.startActivity(intent) }.onFailure {
            Toast.makeText(service, "Açılamadı.", Toast.LENGTH_SHORT).show()
        }
    }

    // Numara adayı: artıyla ya da sıfırla başlayabilen, boşluk/tire/parantezli 10-15 hane.
    // Nokta ve iki nokta yok: "26.11.2026 14:05" gibi tarihler numara sanılıyordu.
    // Satır sonu da yok: alt alta iki numara tek bir uzun numara sanılıp ikisi de kayboluyordu.
    private val NUMBER = Regex("""\+?\(?\d[\d \u00A0()-]{8,18}\d""")
    private const val MAX = 8
    private const val WHATSAPP = "com.whatsapp"
    private const val BUSINESS = "com.whatsapp.w4b"
    private const val CARD_BG = 0xF724272E.toInt()
    private const val ACCENT_CALL = 0xFF2E7D32.toInt()
    private const val ACCENT_WA = 0xFF128C7E.toInt()
}
