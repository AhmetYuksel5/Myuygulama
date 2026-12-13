package com.ahmety.uygulama.feature.ebook

/**
 * PDF sayfasının satırlarını okunacak paragraflara çevirir.
 *
 * PDF'te satır sonu paragraf sonu değil: satırlar olduğu gibi gösterilseydi
 * büyük yazıda her satır ikiye bölünüp merdiven gibi görünürdü. Satırlar
 * birleştiriliyor; paragraf ancak boş satırda ya da sayfanın tam satır
 * genişliğinden belirgin kısa kalan ve cümle sonuyla biten satırdan sonra
 * bitiyor (paragrafın son satırı kısa kalır). Satır sonundaki tireyle
 * bölünmüş kelime ("keli-" + "me") birleşiyor; yalnız rakamdan oluşan
 * satırlar (sayfa numarası) atılıyor.
 */
fun pdfParagraphs(lines: List<String>): List<String> {
    val clean = lines
        .map { it.replace(Regex("\\s+"), " ").trim() }
        .filterNot { it.isNotEmpty() && it.all { c -> c.isDigit() } }
    val lengths = clean.filter { it.isNotEmpty() }.map { it.length }.sorted()
    // Tam satırın uzunluğu: başlık ve paragraf sonları kısa, çoğunluk tam.
    val full = if (lengths.isEmpty()) 0 else lengths[(lengths.size * 4 / 5).coerceAtMost(lengths.lastIndex)]
    val out = mutableListOf<String>()
    val current = StringBuilder()
    fun flush() {
        val text = current.toString().trim()
        if (text.isNotEmpty()) out += text
        current.setLength(0)
    }
    clean.forEach { line ->
        if (line.isEmpty()) {
            flush()
            return@forEach
        }
        when {
            current.isEmpty() -> current.append(line)
            current.length > 1 && current.last() == '-' && current[current.length - 2].isLetter() &&
                line.first().isLowerCase() -> {
                current.setLength(current.length - 1)
                current.append(line)
            }
            else -> current.append(' ').append(line)
        }
        val short = full > 0 && line.length < full * 7 / 10
        if (short && line.last() in PARAGRAPH_END) flush()
    }
    flush()
    return out
}

private const val PARAGRAPH_END = ".!?:…\"”»)"
