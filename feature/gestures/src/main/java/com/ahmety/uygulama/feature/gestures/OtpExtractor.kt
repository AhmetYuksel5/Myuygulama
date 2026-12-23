package com.ahmety.uygulama.feature.gestures

import com.ahmety.uygulama.core.designsystem.MerkezFormat
import java.util.Locale

/**
 * Gelen SMS metninden doğrulama / tek kullanımlık şifre (OTP) kodunu çıkarır.
 *
 * Gerçek Türkiye banka ve servis SMS'lerindeki tuzakları (tarih içindeki yıl,
 * FAST/havale para tutarı, 0850/444 telefon numaraları, uzun kampanya puan
 * kodları ve "para girişi / cihaz eşleştirme" bilgilendirmeleri) elemek için
 * yalnızca açık doğrulama kalıplarına uyan 4–8 haneli kodları kabul eder.
 */
object OtpExtractor {

    private val TR = Locale.forLanguageTag("tr")

    // WebOTP standardı: "@alanadi.com #123456" — en güvenilir biçim.
    private val WEB_OTP = Regex("""@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}\s+#(\d{4,8})\b""")

    // Etiket + iki nokta / tire / boşluk + kod:
    // "dogrulama kodunuz: 250135", "sifreniz:383054", "onay kodunuz 764580",
    // "GUVENLIK KODUNUZ: 465058", "Your OTP is: 7649", "verification code: 123456"
    private val LABELED_CODE = Regex(
        """(?:doğrulama|dogrulama|onay|güvenlik|guvenlik|tek\s+kullan[ıi]ml[ıi]k|geçici|gecici|harcama|sms|giriş|giris|işlem|islem)\s+(?:giriş\s+|giris\s+)?(?:kod\w*|şifre\w*|sifre\w*|parola\w*)\s*(?:[:\-]|is\s*:?)?\s*(\d{4,8})\b""" +
            """|(?:\b(?:şifreniz|sifreniz|kodunuz|otp|passcode|verification\s+code|security\s+code|login\s+code|auth\s+code)\s*(?:[:\-]|is\s*:?)?\s*(\d{4,8})\b)""",
        setOf(RegexOption.IGNORE_CASE),
    )

    // "Teslimat kodunuz: 4821": giriş kodu değil, mesajın geri kalanı (saat, adres) da gerekli.
    // Yalnız "kodunuz" kelimesinin hemen önündeki kelimeye bakılıyor; yazılışlar sadeleştirilmiş.
    private val OTHER_CODES = listOf(
        "teslimat", "indirim", "kampanya", "hediye", "kupon", "promosyon",
        "randevu", "kargo", "rezervasyon", "basvuru", "takip", "musteri",
    )

    // Satır başında kod: bildirim metninde ilk satır gönderici adı ("GuzelHsting\n663191 ..."),
    // bu yüzden MULTILINE gerekli.
    private val LEADING_CODE = Regex("""^\s*(\d{4,8})\b""", setOf(RegexOption.MULTILINE))

    // Gönderici adıyla aynı satırda gelen biçim: "GuzelHsting: 663191 Guzel Hosting dogrulama kodu..."
    private val CODE_BEFORE_CONTEXT = Regex(
        """\b(\d{4,8})\s+(?:[\p{L}0-9.]+\s+){0,3}(?:doğrulama|dogrulama|onay\s+kod|güvenlik\s+kod|guvenlik\s+kod|tek\s+kullan[ıi]ml[ıi]k)""",
        setOf(RegexOption.IGNORE_CASE),
    )

    // Başta kod olduğunda mesajın gerçekten doğrulama mesajı olduğunu kanıtlayan ifadeler.
    private val LEADING_CONTEXT = Regex(
        """doğrulama|dogrulama|onay\s+kod|güvenlik\s+kod|guvenlik\s+kod|tek\s+kullan[ıi]ml[ıi]k|\botp\b|verification|security\s+code|passcode""",
        setOf(RegexOption.IGNORE_CASE),
    )

    // Mesajın doğrulama değil bilgi / kampanya olduğunu gösteren kalıplar.
    private val NON_OTP_SIGNALS = Regex(
        """para\s+girişi|para\s+transferi|hesap\s+bakiyesi|eşleştirmeniz\s+yapılmıştır|puan\s+kodunu|indirim\s+tutari""",
        setOf(RegexOption.IGNORE_CASE),
    )

    // Tarih (07.12.2026, 07/12/2026, 2026-12-07) ve telefon numaraları (0850 220 50 00, 444 24 00) temizlenir.
    private val DATE_TOKEN = Regex("""\b\d{1,2}[./-]\d{1,2}[./-]\d{2,4}\b|\b\d{4}[./-]\d{1,2}[./-]\d{1,2}\b""")
    private val PHONE_TOKEN = Regex("""\b(?:0850|444|0\d{3})[\s\-]?\d{3}[\s\-]?\d{2}[\s\-]?\d{2}\b|\b0850\b""")
    private val MONEY_TOKEN = Regex("""\b\d{1,3}(?:[.,]\d{3})*(?:[.,]\d{2})?\s*(?:TL|TRY|USD|EUR|GBP|QAR)\b""", RegexOption.IGNORE_CASE)

    /**
     * Metinde doğrulama kodu varsa yalnızca rakamlardan oluşan kodu döner;
     * yoksa `null`.
     */
    fun extract(raw: String): String? {
        if (raw.isBlank()) return null

        // 1) WebOTP biçimi varsa tartışmasız odur.
        WEB_OTP.find(raw)?.groupValues?.getOrNull(1)?.let { return it }

        // 2) Tarih, telefon ve para tutarlarını maskele ki içindeki sayılar kod sanılmasın.
        val cleaned = raw
            .replace(DATE_TOKEN, " ")
            .replace(MONEY_TOKEN, " ")
            .replace(PHONE_TOKEN, " ")

        // 3) Açık etiketli kod ("sifreniz:383054", "dogrulama kodunuz: 250135", "Your OTP is: 7649").
        var otherCode = false
        LABELED_CODE.findAll(cleaned).forEach { match ->
            val code = match.groupValues.drop(1).firstOrNull { it.isNotEmpty() }
            when {
                code == null || isLikelyYear(code) -> Unit
                match.groupValues[2].isNotEmpty() && followsOtherCode(cleaned, match.range.first) -> otherCode = true
                else -> return code
            }
        }
        if (otherCode) return null

        // 4) Bilgilendirme / kampanya mesajıysa gevşek eşleşmeye geçme.
        if (NON_OTP_SIGNALS.containsMatchIn(raw.lowercase(TR))) return null

        // 5) Satır başındaki veya doğrulama ifadesinin hemen önündeki kod ("GuzelHsting\n663191 Guzel Hosting dogrulama kodu...").
        if (LEADING_CONTEXT.containsMatchIn(cleaned)) {
            LEADING_CODE.findAll(cleaned).map { it.groupValues[1] }.firstOrNull { !isLikelyYear(it) }?.let { return it }
            CODE_BEFORE_CONTEXT.find(cleaned)?.groupValues?.getOrNull(1)?.let { code ->
                if (!isLikelyYear(code)) return code
            }
        }

        return null
    }

    private fun followsOtherCode(text: String, at: Int): Boolean {
        val word = MerkezFormat.fold(text.substring(0, at)).trimEnd().takeLastWhile { it.isLetter() }
        return OTHER_CODES.any { word.startsWith(it) }
    }

    /**
     * Bir bildirimdeki en yeni mesajın yazıları, güvenilirlik sırasıyla. Satır listesi ve
     * durum çubuğu yazısı yalnız mesaj başka yerde bulunmuyorsa: listede eski mesaj da olabilir.
     */
    internal fun newestTexts(
        title: String,
        text: String,
        messages: List<String>,
        lines: List<String>,
        ticker: String,
    ): List<String> = buildList {
        add(text)
        when {
            messages.isNotEmpty() -> add(messages.last())
            lines.isNotEmpty() -> if (text !in lines) add(lines.last())
            // Çubuk yazısı "gönderici: mesaj" biçiminde; gönderici numarası kod sanılmasın.
            else -> add(ticker.removePrefix(title).trimStart(':', ' '))
        }
    }.filter { it.isNotBlank() }

    private fun isLikelyYear(code: String): Boolean =
        code.length == 4 && (code.startsWith("19") || code.startsWith("20"))
}
