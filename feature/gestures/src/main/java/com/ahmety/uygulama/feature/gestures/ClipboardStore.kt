package com.ahmety.uygulama.feature.gestures

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID

/** Panoda saklanan tek bir kopya. */
data class ClipboardItem(
    val id: String,
    val text: String,
    val timestamp: Long,
    val pinned: Boolean = false,
    val sourcePkg: String = "",
    /** Sıfırdan büyükse bu milisaniye zamanından sonra kendiliğinden silinir (ör. kart numarası). */
    val expiresAt: Long = 0L,
)

/** Tek dokunuşla yapıştırılabilen hazır metin kalıbı (`{Alan}` boşluklarını destekler). */
data class ClipboardSnippet(
    val id: String,
    val title: String,
    val body: String,
)

/** Kopyalanan metinden çıkarılan akıllı etiket. */
sealed class ClipboardTag {
    data class Phone(val normalized: String, val display: String) : ClipboardTag()
    data class Iban(val iban: String) : ClipboardTag()
    data class Url(val url: String) : ClipboardTag()
    data class Address(val query: String) : ClipboardTag()
}

/**
 * Pano geçmişi, sabitlenenler, hazır metinler, akıllı etiketler ve hassas veri koruması.
 *
 * Tüm kayıtlar yalnızca cihaz içi özel dosyada (`clipboard_store.json`) tutulur;
 * ağa gönderilmez. Android 13+ panoyu 1 saat sonra temizlese de burada saklanır.
 */
object ClipboardStore {

    private const val PREFS_NAME = "merkez_pano"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_LAST_CLIP = "son_kopya_ani"
    private const val STORE_FILE = "clipboard_store.json"
    private const val MAX_HISTORY = 150
    private const val MAX_TEXT_CHARS = 12_000
    internal const val EPHEMERAL_TTL_MS = 5 * 60 * 1_000L

    private val lock = Any()
    private val TR = Locale.forLanguageTag("tr")

    private val PASSWORD_MANAGERS = listOf(
        "1password", "onepassword", "bitwarden", "keepass", "dashlane", "lastpass",
        "protonpass", "enpass", "nordpass", "authenticator", "authy",
        "keychain", "passbolt", "vaultwarden",
    )

    private val IBAN_REGEX = Regex("""(?i)\bTR\s*\d{2}(?:[\s-]?\d{4}){5}[\s-]?\d{2}\b""")
    private val URL_REGEX = Regex("""(?i)\b(?:https?://|www\.)[^\s<>"]+""")
    private val CARD_REGEX = Regex("""(?<!\d)(?:\d{4}[\s-]?){3}\d{4}(?!\d)""")
    private val PLACEHOLDER_REGEX = Regex("""\{([^{}]{1,32})\}""")
    private val ADDRESS_HINTS = listOf(
        "mah.", "mahallesi", "cad.", "caddesi", "sok.", "sokağı", "sokak",
        "bulvar", "blv.", "no:", "kat:", "daire", "apt.", "sitesi", "plaza",
        "iş merkezi", "organize sanayi",
    )
    /** "no 14", "no: 14": düz aranınca "not" kelimesi de kapı numarası sayılıyordu. */
    private val DOOR_NO = Regex("""\bno\s*[:.]?\s*\d""")

    fun isEnabled(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    /**
     * Son işlenen kopyanın panoya konduğu an. Panel her açılışta panoyu okuyor; bu
     * tutulmayınca silinen kayıt geri geliyor, kart numarasının süresi baştan başlıyordu.
     */
    internal fun lastClipAt(context: Context): Long =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getLong(KEY_LAST_CLIP, 0L)

    internal fun setLastClipAt(context: Context, atMs: Long) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putLong(KEY_LAST_CLIP, atMs).apply()
    }

    /**
     * Banka/ödeme uygulamaları, şifre yöneticileri, şifre kutuları ve Android 13+
     * hassas pano bayrağı taşıyan kopyalar hiçbir zaman kaydedilmez.
     */
    fun shouldIgnore(
        sourcePkg: String,
        isPasswordField: Boolean = false,
        isSensitiveExtra: Boolean = false,
    ): Boolean {
        if (isPasswordField || isSensitiveExtra) return true
        val pkg = sourcePkg.trim().lowercase(Locale.ROOT)
        if (pkg.isEmpty()) return false
        if (runCatching { ScreenAsk.isSensitive(pkg) }.getOrDefault(false)) return true
        return PASSWORD_MANAGERS.any { pkg.contains(it) }
    }

    /** Yazı bir IBAN ve en çok kısa bir ad/banka adı: başka bilgi taşımıyor. */
    fun isIbanOnly(text: String): Boolean {
        val clean = text.trim()
        if (clean.length > 120) return false
        val match = IBAN_REGEX.find(clean) ?: return false
        val rest = clean.removeRange(match.range).replace(Regex("[^\\p{L}\\d]+"), " ").trim()
        // Kalan yazıda rakam yoksa (ad, "IBAN", banka adı) yalnız IBAN sayılıyor.
        return rest.none { it.isDigit() }
    }

    /** 16 haneli ödeme kartı numarası içeriyorsa 5 dakika sonra kendiliğinden silinir. */
    fun isEphemeralSecret(text: String): Boolean {
        // IBAN'ın dörtlü grupları on IBAN'dan birinde kart denetiminden de geçiyor.
        return CARD_REGEX.findAll(IBAN_REGEX.replace(text, " ")).any { match ->
            val digits = match.value.filter { it.isDigit() }
            digits.length == 16 && luhnValid(digits)
        }
    }

    private fun luhnValid(digits: String): Boolean {
        var sum = 0
        var dbl = false
        for (i in digits.length - 1 downTo 0) {
            var d = digits[i] - '0'
            if (dbl) {
                d *= 2
                if (d > 9) d -= 9
            }
            sum += d
            dbl = !dbl
        }
        return sum % 10 == 0
    }

    /**
     * Görselin baytları yazıya çevrilmiş mi? Bir uygulama resmi panoya koyunca
     * Android onu metne zorlayabiliyor; geçmişte "����.ExifMM*…" gibi okunmaz
     * satırlar çıkıyordu (kullanıcı 2026-12-13). Yalnız baştaki 2000 harfe
     * bakılır: ikili veri hep en baştan bozuk başlıyor, her açılışta 150 kaydı
     * baştan sona taramak da gereksiz olurdu.
     */
    fun looksLikeBinaryJunk(text: String): Boolean {
        val head = if (text.length > 2_000) text.substring(0, 2_000) else text
        if (head.isEmpty()) return false
        var replacement = 0
        var control = 0
        for (ch in head) {
            when {
                ch == '\uFFFD' -> replacement++
                ch == '\n' || ch == '\r' || ch == '\t' -> Unit
                ch.code < 0x20 || ch.code in 0x7F..0x9F -> control++
            }
        }
        val bad = replacement + control
        // Düzgün metinde tek tük bozuk harf olabilir (yanlış kodlanmış bir
        // ad gibi); birkaç tane birden ya da oranca yüksekse ikili veridir.
        if (replacement >= 4 || control >= 4) return true
        if (bad >= 2 && bad * 20 > head.length) return true
        // Resim dosyası imzası yanında tek bir bozuk harf bile yeterli kanıt.
        val magic = BINARY_MAGIC.any { head.contains(it) }
        return magic && bad >= 1
    }

    private val BINARY_MAGIC = listOf("Exif", "JFIF", "PNG\r\n", "IHDR", "IDAT", "GIF89a", "GIF87a", "WEBPVP8", "ftypheic", "ftypmif1")

    /** Metindeki telefon, IBAN, bağlantı ve adres etiketlerini çıkarır. */
    fun detectTags(text: String): List<ClipboardTag> {
        val clean = text.trim()
        if (clean.isEmpty()) return emptyList()
        val tags = mutableListOf<ClipboardTag>()

        IBAN_REGEX.find(clean)?.let { m ->
            val compact = m.value.replace(Regex("[\\s-]"), "").uppercase(Locale.ROOT)
            if (compact.length == 26) tags += ClipboardTag.Iban(compact)
        }

        // IBAN'ın içindeki rakamlar telefon numarası sanılmasın diye çıkarılır.
        val withoutIban = IBAN_REGEX.replace(clean, " ")
        ScreenNumbers.find(withoutIban).firstOrNull()?.let { num ->
            tags += ClipboardTag.Phone(num, ScreenNumbers.pretty(num))
        }

        URL_REGEX.find(clean)?.let { m ->
            val raw = m.value.trimEnd('.', ',', ')', ']', ';')
            val full = if (raw.startsWith("http://", true) || raw.startsWith("https://", true)) {
                raw
            } else {
                "https://$raw"
            }
            tags += ClipboardTag.Url(full)
        }

        if (looksLikeAddress(clean)) {
            tags += ClipboardTag.Address(clean.replace('\n', ' ').take(180))
        }

        return tags
    }

    private fun looksLikeAddress(text: String): Boolean {
        if (text.length < 12 || text.length > 320) return false
        if (URL_REGEX.containsMatchIn(text)) return false
        val lower = text.lowercase(TR)
        val hits = ADDRESS_HINTS.filter { lower.contains(it) }
        // "Fatura no: 12345" tek başına adres değil; kapı numarasının yanında yer adı da olmalı.
        return hits.size >= 2 || (hits.any { it != "no:" } && DOOR_NO.containsMatchIn(lower))
    }

    /** Kopyanın yaşı: "şimdi", "5 dk", "3 sa", "dün", "4 gün". Bir günden eskiler takvim gününe göre. */
    internal fun agoText(
        atMs: Long,
        nowMs: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        if (atMs <= 0L) return ""
        val sec = ((nowMs - atMs) / 1_000L).coerceAtLeast(0L)
        if (sec < 60L) return "şimdi"
        if (sec < 3_600L) return "${sec / 60L} dk"
        if (sec < 86_400L) return "${sec / 3_600L} sa"
        fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        val days = ChronoUnit.DAYS.between(day(atMs), day(nowMs))
        return if (days <= 1L) "dün" else "$days gün"
    }

    /** Hazır metindeki `{Alan}` boşluk adlarını sırayla ve tekrarsız döndürür. */
    fun extractPlaceholders(body: String): List<String> =
        PLACEHOLDER_REGEX.findAll(body)
            .map { it.groupValues[1].trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()

    /** Hazır metindeki `{Alan}` boşluklarını verilen değerlerle doldurur. */
    fun fillTemplate(body: String, values: Map<String, String>): String =
        PLACEHOLDER_REGEX.replace(body) { match ->
            val key = match.groupValues[1].trim()
            values[key]?.takeIf { it.isNotEmpty() } ?: match.value
        }

    // ---- Kalıcı okuma ve yazma ----

    fun items(context: Context, nowMs: Long = System.currentTimeMillis()): List<ClipboardItem> = synchronized(lock) {
        val state = readState(context)
        // Önceki sürümlerin kaydettiği görsel çöpü de burada temizleniyor;
        // ayrı bir "bir kerelik" bayrağa gerek yok, tarama ucuz.
        val active = state.items.filter {
            (it.expiresAt == 0L || it.expiresAt > nowMs) && !looksLikeBinaryJunk(it.text)
        }
        if (active.size != state.items.size) {
            writeState(context, state.copy(items = active))
        }
        active.sortedWith(compareByDescending<ClipboardItem> { it.pinned }.thenByDescending { it.timestamp })
    }

    fun snippets(context: Context): List<ClipboardSnippet> = synchronized(lock) {
        readState(context).snippets
    }

    fun addCopy(
        context: Context,
        rawText: String,
        sourcePkg: String = "",
        isPasswordField: Boolean = false,
        isSensitiveExtra: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
        /** Panoya konduğu an; panel açılınca okunan eski kopya "şimdi" görünmesin. */
        copiedAtMs: Long = nowMs,
    ): Boolean = synchronized(lock) {
        if (!isEnabled(context)) return false
        // IBAN paylaşılmak için kopyalanıyor: bankadan ya da "hassas" işaretiyle gelse de
        // yazı yalnız IBAN'sa (yanında ad olabilir) kaydediliyor (kullanıcı 2026-12-20:
        // "IBAN kopyaladığım panoda gözükmemişti"). Şifre kutusu ve şifre yöneticisi hariç.
        val ibanOnly = isIbanOnly(rawText) && !isPasswordField &&
            PASSWORD_MANAGERS.none { sourcePkg.lowercase(Locale.ROOT).contains(it) }
        if (!ibanOnly && shouldIgnore(sourcePkg, isPasswordField, isSensitiveExtra)) return false
        val text = rawText.trim().take(MAX_TEXT_CHARS)
        if (text.isEmpty()) return false
        if (looksLikeBinaryJunk(text)) return false
        val secretUntil = if (isEphemeralSecret(text)) copiedAtMs + EPHEMERAL_TTL_MS else 0L

        val state = readState(context)
        val active = state.items.filter { it.expiresAt == 0L || it.expiresAt > nowMs }.toMutableList()
        val existingIdx = active.indexOfFirst { it.text == text }
        val wasPinned = if (existingIdx >= 0) active.removeAt(existingIdx).pinned else false

        val expiresAt = if (wasPinned) 0L else secretUntil
        // Süresi çoktan dolmuş kart numarası yeniden kaydedilmesin.
        if (expiresAt in 1L..nowMs) return false
        active.add(
            0,
            ClipboardItem(
                id = UUID.randomUUID().toString(),
                text = text,
                timestamp = copiedAtMs,
                pinned = wasPinned,
                sourcePkg = sourcePkg,
                expiresAt = expiresAt,
            ),
        )

        // Sabitlenenler hiç silinmez; yalnız sabitlenmemiş geçmiş sınırlandırılır.
        val pinned = active.filter { it.pinned }
        val unpinned = active.filter { !it.pinned }.take(MAX_HISTORY)
        writeState(context, state.copy(items = pinned + unpinned))
        true
    }

    fun togglePin(context: Context, id: String) = synchronized(lock) {
        val state = readState(context)
        val updated = state.items.map { item ->
            if (item.id == id) {
                val nextPinned = !item.pinned
                // Sabitlerken süre siliniyor; sabiti kalkan kart numarası yeniden süreli olmalı.
                val until = if (!nextPinned && isEphemeralSecret(item.text)) {
                    System.currentTimeMillis() + EPHEMERAL_TTL_MS
                } else {
                    0L
                }
                item.copy(pinned = nextPinned, expiresAt = until)
            } else {
                item
            }
        }
        writeState(context, state.copy(items = updated))
    }

    fun deleteItem(context: Context, id: String) = synchronized(lock) {
        val state = readState(context)
        writeState(context, state.copy(items = state.items.filterNot { it.id == id }))
    }

    /** Kopyanın metnini değiştirir; boş metin kaydı silmez, yok sayılır. */
    fun updateText(context: Context, id: String, newText: String) = synchronized(lock) {
        val text = newText.trim().take(MAX_TEXT_CHARS)
        if (text.isEmpty()) return@synchronized
        val state = readState(context)
        writeState(context, state.copy(items = state.items.map { if (it.id == id) it.copy(text = text) else it }))
    }

    /** Sabitlenmemişleri siler; silinenleri döndürür ki "Geri al" yerine koyabilsin. */
    fun clearUnpinned(context: Context): List<ClipboardItem> = synchronized(lock) {
        val state = readState(context)
        val (kept, gone) = state.items.partition { it.pinned }
        writeState(context, state.copy(items = kept))
        gone
    }

    /** [clearUnpinned] ile silinenleri geri koyar; bu arada yeniden kopyalanmış olan iki kez girmesin. */
    internal fun restore(context: Context, gone: List<ClipboardItem>) = synchronized(lock) {
        val state = readState(context)
        val known = state.items.mapTo(HashSet()) { it.text }
        writeState(context, state.copy(items = state.items + gone.filter { it.text !in known }))
    }

    fun saveSnippet(context: Context, title: String, body: String, id: String? = null) = synchronized(lock) {
        val cleanTitle = title.trim()
        val cleanBody = body.trim()
        if (cleanTitle.isEmpty() || cleanBody.isEmpty()) return
        val state = readState(context)
        val list = state.snippets.toMutableList()
        val existingIdx = if (id != null) list.indexOfFirst { it.id == id } else -1
        val snippet = ClipboardSnippet(id ?: UUID.randomUUID().toString(), cleanTitle, cleanBody)
        if (existingIdx >= 0) list[existingIdx] = snippet else list.add(0, snippet)
        writeState(context, state.copy(snippets = list))
    }

    fun deleteSnippet(context: Context, id: String) = synchronized(lock) {
        val state = readState(context)
        writeState(context, state.copy(snippets = state.snippets.filterNot { it.id == id }))
    }

    private data class StoreState(
        val items: List<ClipboardItem> = emptyList(),
        val snippets: List<ClipboardSnippet> = emptyList(),
    )

    private fun storeFile(context: Context): File = File(context.applicationContext.filesDir, STORE_FILE)

    /** Dosya var ama okunamadı (ör. telefon meşgul): boş sayılıp üstüne yazılmasın. */
    private var unreadable = false

    private fun readState(context: Context): StoreState {
        val file = storeFile(context)
        unreadable = false
        // Önce dosyanın varlığına bakılmıyor: yarım kalan yazmanın yedeğini AtomicFile okurken geri getiriyor.
        val raw = try {
            AtomicFile(file).readFully().toString(Charsets.UTF_8)
        } catch (_: FileNotFoundException) {
            unreadable = file.exists()
            return StoreState()
        } catch (_: IOException) {
            unreadable = true
            return StoreState()
        }
        return runCatching {
            val root = JSONObject(raw)
            val itemsArr = root.optJSONArray("items") ?: JSONArray()
            val items = (0 until itemsArr.length()).mapNotNull { i ->
                val o = itemsArr.optJSONObject(i) ?: return@mapNotNull null
                val text = o.optString("text")
                if (text.isEmpty()) return@mapNotNull null
                ClipboardItem(
                    id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                    text = text,
                    timestamp = o.optLong("ts", 0L),
                    pinned = o.optBoolean("pinned", false),
                    sourcePkg = o.optString("pkg"),
                    expiresAt = o.optLong("exp", 0L),
                )
            }
            val snipsArr = root.optJSONArray("snippets") ?: JSONArray()
            val snippets = (0 until snipsArr.length()).mapNotNull { i ->
                val o = snipsArr.optJSONObject(i) ?: return@mapNotNull null
                val title = o.optString("title").trim()
                val body = o.optString("body").trim()
                if (title.isEmpty() || body.isEmpty()) return@mapNotNull null
                ClipboardSnippet(
                    id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                    title = title,
                    body = body,
                )
            }
            StoreState(items, snippets)
        }.getOrElse { error ->
            // Bozuk dosya kenara alınıyor; sıradaki kopya üstüne yazınca sabitlenenler kurtarılamazdı.
            // Başka bir hata (bellek yetmedi) dosyanın bozuk olduğunu göstermiyor.
            if (error is JSONException) {
                runCatching { file.renameTo(File(file.path + ".bad")) }
            } else {
                unreadable = true
            }
            StoreState()
        }
    }

    private fun writeState(context: Context, state: StoreState) {
        if (unreadable) return
        val root = JSONObject()
        val itemsArr = JSONArray()
        state.items.forEach { item ->
            itemsArr.put(
                JSONObject()
                    .put("id", item.id)
                    .put("text", item.text)
                    .put("ts", item.timestamp)
                    .put("pinned", item.pinned)
                    .put("pkg", item.sourcePkg)
                    .put("exp", item.expiresAt),
            )
        }
        val snipsArr = JSONArray()
        state.snippets.forEach { snip ->
            snipsArr.put(
                JSONObject()
                    .put("id", snip.id)
                    .put("title", snip.title)
                    .put("body", snip.body),
            )
        }
        root.put("items", itemsArr)
        root.put("snippets", snipsArr)
        // Doğrudan üstüne yazılırken süreç ölürse dosya yarım kalıyor, bütün kayıtlar gidiyordu.
        val file = AtomicFile(storeFile(context))
        val out = runCatching { file.startWrite() }.getOrNull() ?: return
        try {
            out.write(root.toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(out)
        } catch (_: IOException) {
            file.failWrite(out)
        }
    }
}
