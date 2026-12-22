package com.ahmety.uygulama.feature.vocab

import android.content.Context
import android.net.Uri
import com.ahmety.uygulama.core.database.repository.EntryRepository
import com.ahmety.uygulama.core.designsystem.highlightKey
import com.ahmety.uygulama.core.model.EntryType
import com.ahmety.uygulama.core.model.HighlightRef
import com.ahmety.uygulama.core.model.penFor
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import javax.inject.Inject
import javax.inject.Singleton

/** Çözümlenmiş dosya: listenin adı ve içindeki maddeler. */
data class ParsedWordList(val name: String, val entries: List<String>)

/** Yükleme sonucu; ekranda ne olduğunu yazabilmek için. */
data class WordListImportResult(
    val name: String,
    val added: Int,
    val skipped: Int,
)

/**
 * Dışarıdan gelen kelime listesi dosyasını çözer.
 *
 * Biçim kasıtlı olarak gevşek: elde ne varsa yüklenebilsin. Her satır bir
 * madde, ilk dolu satır listenin adı. Tırnak zorunlu değil; tırnaklıysa
 * kaldırılıyor.
 *
 * Virgülden bölmüyoruz. Bölseydik "The truth is, probably, just an
 * inconvenience" cümlesi üç parçaya ayrılırdı — oysa CSV'de tırnak içindeki
 * virgül metnin parçası. Bir satır tek madde demek, nokta.
 */
object WordListFile {

    fun parse(raw: String): ParsedWordList? {
        val lines = raw.removePrefix("﻿")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .split('\n')
            .map { unquote(it.trim()) }
            .filter { it.isNotBlank() }
        if (lines.size < 2) return null

        val name = lines.first()
        // Aynı madde iki kez geçerse bir kez alınıyor; büyük/küçük harf farkı
        // ayrı madde saymıyor. Anahtar kartınki: lowercase «dış» ile «diş»i
        // tek madde sayıp birini atıyordu.
        val seen = HashSet<String>()
        val entries = lines.drop(1).filter { seen.add(WordStoreKey.of(it)) }
        return if (entries.isEmpty()) null else ParsedWordList(name, entries)
    }

    /**
     * Tırnakları kaldırır.
     *
     * CSV'de tırnak içindeki tırnak iki kez yazılıyor (`""`); geri
     * çeviriyoruz. Satırın sonunda tek başına kalan virgül de tek sütunlu
     * bir CSV satırının artığı, o da gidiyor.
     */
    private fun unquote(line: String): String {
        val trimmed = line.trim().removeSuffix(",").trim()
        if (trimmed.length < 2 || !trimmed.startsWith('"')) return trimmed

        val out = StringBuilder(trimmed.length)
        var index = 1
        while (index < trimmed.length) {
            val char = trimmed[index]
            if (char != '"') {
                out.append(char)
                index++
                continue
            }
            // İki tırnak yan yana: metnin içindeki tırnak.
            if (index + 1 < trimmed.length && trimmed[index + 1] == '"') {
                out.append('"')
                index += 2
                continue
            }
            // Tek tırnak: alan burada bitiyor. Arkasından ayırıcı değil de yazı geliyorsa
            // satır bir CSV alanı değil, alıntıyla başlayan düz cümle: bütünü madde.
            val next = trimmed.substring(index + 1).trimStart(' ').firstOrNull()
            if (next != null && next !in ",;\t") return trimmed
            break
        }
        return out.toString().trim()
    }
}

/**
 * Dosyanın yazısı; metin değilse (PDF, EPUB, ZIP…) null.
 *
 * Türkçe Excel ve Not Defteri listeyi çoğu zaman Windows-1254 ya da UTF-16 ile
 * kaydediyor; hepsi UTF-8 sayılınca ş, ğ ve ı bozuk geliyordu.
 */
internal fun decodeWordList(bytes: ByteArray): String? {
    fun startsWith(vararg head: Int) =
        bytes.size >= head.size && head.indices.all { bytes[it].toInt() and 0xFF == head[it] }
    return when {
        startsWith(0xFF, 0xFE) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        startsWith(0xFE, 0xFF) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        startsWith('%'.code, 'P'.code, 'D'.code, 'F'.code) -> null
        startsWith('P'.code, 'K'.code, 3, 4) -> null
        // Düz yazıda sıfır baytı olmaz: resim, veritabanı ya da başka bir ikili dosya.
        bytes.any { it.toInt() == 0 } -> null
        else -> runCatching {
            // Yeni çözücü geçersiz baytta hata veriyor; String(…) sessizce soru işareti koyuyordu.
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        }.getOrElse { String(bytes, charset("windows-1254")) }
    }
}

/**
 * Yüklenen listeleri kaydeder.
 *
 * Liste, kitap ve filmle aynı kayıt türünü kullanıyor: böylece kelime
 * listesinde "şu listeden" diye süzülebiliyor. Farkı okunacak bir metninin
 * olmaması — kitaplıkta görünmüyor.
 */
@Singleton
class WordListRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val entryRepository: EntryRepository,
) {

    suspend fun read(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                decodeWordList(stream.readBytes())
            }
        }.getOrNull()
    }

    suspend fun import(list: ParsedWordList): WordListImportResult {
        val document = entryRepository.createEntry(
            type = EntryType.DOCUMENT,
            title = list.name,
            body = "Yüklenen liste",
            source = HighlightRef.WORDLIST_SOURCE_MARKER,
        )

        // Zaten çalıştığın bir madde ikinci kez eklenmesin: kelime listesi
        // aynı yazımı tek satır gösteriyor, ikinci kayıt görünmeyen bir
        // artık olarak kalırdı.
        val existing = entryRepository.listByType(EntryType.HIGHLIGHT)
            // Sarı ve yeşil işaretler kelime listesinde değil; onlar maddeyi engellemesin.
            .filter { HighlightRef.color(it.source) in HighlightRef.STUDIED_COLORS }
            // Kart listesiyle aynı anahtar: lowercase "DIŞ"ı "diş" sayıyordu.
            .map { highlightKey(it.title) }
            .toSet()

        var added = 0
        var skipped = 0
        list.entries.forEach { entry ->
            if (highlightKey(entry) in existing) {
                skipped++
                return@forEach
            }
            entryRepository.createEntry(
                type = EntryType.HIGHLIGHT,
                title = entry,
                body = "",
                source = HighlightRef.encode(
                    kind = HighlightRef.KIND_LIST,
                    sourceId = document,
                    color = penFor(entry),
                ),
            )
            added++
        }
        return WordListImportResult(name = list.name, added = added, skipped = skipped)
    }
}
