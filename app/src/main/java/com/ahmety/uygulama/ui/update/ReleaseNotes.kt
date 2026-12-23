package com.ahmety.uygulama.ui.update

/** Sürüm notunun tek bir parçası. */
sealed interface NoteBlock {
    /** Birleşik notta sürümün numarası ("0.300"); ardından o sürümün başlığı geliyor. */
    data class Version(val text: String) : NoteBlock

    /** İlk satır: sürümün özeti. */
    data class Heading(val text: String) : NoteBlock

    data class Paragraph(val text: String) : NoteBlock

    /** `- ` ile başlayan satır. */
    data class Bullet(val text: String) : NoteBlock
}

/**
 * Sürüm notunu okunur parçalara böler.
 *
 * Not, commit iletisinin kendisi ve commit iletileri yetmiş iki sütunda
 * elle sarılıyor. Ham hâlini basınca o sarmalar ekranda satır sonu olarak
 * çıkıyor ve metin olmaması gereken yerlerde bölünüyordu. Burada tek satır
 * sonları geri açılıyor: paragrafı boş satır ayırıyor, satır sonu değil.
 *
 * Commit'in altındaki künye satırları (yardımcı yazar, oturum bağlantısı,
 * `[skip ci]`) nota ait değil; atılıyorlar.
 */
fun formatReleaseNotes(raw: String): List<NoteBlock> {
    val blocks = mutableListOf<NoteBlock>()
    val current = StringBuilder()
    var bullet = false
    var first = true

    fun flush() {
        val text = current.toString().trim()
        current.clear()
        if (text.isEmpty()) {
            bullet = false
            return
        }
        blocks += when {
            bullet -> NoteBlock.Bullet(text)
            first -> NoteBlock.Heading(text)
            else -> NoteBlock.Paragraph(text)
        }
        first = false
        bullet = false
    }

    raw.replace("\r\n", "\n").split('\n').forEach { line ->
        val trimmed = line.trim()
        when {
            trimmed.isEmpty() -> flush()
            // Yalnız parçanın başında: cümle içinde sarılan bir sayı sürüm değil.
            current.isEmpty() && VERSION_LINE.matches(trimmed) -> {
                blocks += NoteBlock.Version(trimmed)
                first = true
            }
            isTrailer(trimmed) -> flush()
            isBulletStart(trimmed) -> {
                flush()
                bullet = true
                current.append(trimmed.drop(1).trim())
            }
            else -> {
                if (current.isNotEmpty()) current.append(' ')
                current.append(trimmed)
            }
        }
    }
    flush()
    return blocks
}

/** Birleşik notta her sürümün başına yazılan numara ("0.300"). */
private val VERSION_LINE = Regex("""0\.\d+""")

private fun isBulletStart(line: String): Boolean =
    line.length > 2 && line[1] == ' ' && (line[0] == '-' || line[0] == '*' || line[0] == '•')

private fun isTrailer(line: String): Boolean =
    line.startsWith("Co-Authored-By:", ignoreCase = true) ||
        line.startsWith("Claude-Session:", ignoreCase = true) ||
        line.startsWith("Generated with", ignoreCase = true) ||
        line == "[skip ci]"

/**
 * Notun öne çıkan ilk maddesi ("Güncellendi" bildiriminin metni). Madde
 * yoksa başlığa düşülmüyor: başlık commit'in kısa adı, kullanıcıya
 * yazılmış bir cümle değil.
 */
fun firstReleaseNote(raw: String): String? =
    formatReleaseNotes(raw).firstNotNullOfOrNull { (it as? NoteBlock.Bullet)?.text }
