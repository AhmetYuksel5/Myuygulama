package com.ahmety.uygulama.feature.ebook

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Bölüm adları: okuyucu "Sonraki: ch003.xhtml" yazıyordu. Pandoc her
 * bölümün <title>'ına dosya adını koyuyor; ad içindekiler tablosundan
 * gelmeli, yoksa boş kalmalı.
 */
class EpubParserTest {

    @Test
    fun dosyaAdiBolumAdiSayilmaz() {
        assertEquals("", EpubParser.cleanTitle("ch003.xhtml"))
        assertEquals("", EpubParser.cleanTitle("index_split_001.html"))
        assertEquals("", EpubParser.cleanTitle("Text/part0003.htm"))
        assertEquals("", EpubParser.cleanTitle("OEBPS/Text/chapter"))
        assertEquals("Chapter 3", EpubParser.cleanTitle(" Chapter 3 "))
        assertEquals("Mr. Smith goes to Washington", EpubParser.cleanTitle("Mr. Smith goes to Washington"))
        assertEquals("3. Bölüm", EpubParser.cleanTitle("3. Bölüm"))
    }

    @Test
    fun adlarIcindekilerdenBaslikla_yoksaBos() {
        val file = File.createTempFile("kitap", ".epub")
        try {
            ZipOutputStream(file.outputStream()).use { zip ->
                fun put(name: String, text: String) {
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(text.toByteArray())
                    zip.closeEntry()
                }
                put(
                    "META-INF/container.xml",
                    """<?xml version="1.0"?><container><rootfiles><rootfile full-path="EPUB/content.opf"/></rootfiles></container>""",
                )
                put(
                    "EPUB/content.opf",
                    """<?xml version="1.0"?><package><metadata><dc:title>Kitap Adı</dc:title></metadata>
                    <manifest>
                      <item id="nav" href="nav.xhtml" properties="nav" media-type="application/xhtml+xml"/>
                      <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
                      <item id="c1" href="text/ch001.xhtml" media-type="application/xhtml+xml"/>
                      <item id="c2" href="text/ch002.xhtml" media-type="application/xhtml+xml"/>
                      <item id="c3" href="text/ch003.xhtml" media-type="application/xhtml+xml"/>
                      <item id="c4" href="text/ch004.xhtml" media-type="application/xhtml+xml"/>
                    </manifest>
                    <spine toc="ncx"><itemref idref="c1"/><itemref idref="c2"/><itemref idref="c3"/><itemref idref="c4"/></spine></package>""",
                )
                put(
                    "EPUB/nav.xhtml",
                    """<?xml version="1.0"?><html xmlns:epub="http://www.idpf.org/2007/ops"><body>
                    <nav epub:type="landmarks"><ol><li><a href="text/ch002.xhtml">Yanlış</a></li></ol></nav>
                    <nav epub:type="toc"><ol>
                      <li><a href="text/ch001.xhtml">Birinci Bölüm</a>
                        <ol><li><a href="text/ch001.xhtml#alt">Alt başlık</a></li></ol></li>
                    </ol></nav></body></html>""",
                )
                put(
                    "EPUB/toc.ncx",
                    """<?xml version="1.0"?><ncx><navMap>
                    <navPoint><navLabel><text>NCX Birinci</text></navLabel><content src="text/ch001.xhtml"/></navPoint>
                    <navPoint><navLabel><text>ch002.xhtml</text></navLabel><content src="text/ch002.xhtml"/></navPoint>
                    </navMap></ncx>""",
                )
                val body = "<p>Bir paragraf metni.</p>"
                put("EPUB/text/ch001.xhtml", "<html><head><title>ch001.xhtml</title></head><body>$body</body></html>")
                put("EPUB/text/ch002.xhtml", "<html><head><title>ch002.xhtml</title></head><body><h1>İkinci</h1>$body</body></html>")
                put("EPUB/text/ch003.xhtml", "<html><head><title>Kitap Adı</title></head><body>$body</body></html>")
                put("EPUB/text/ch004.xhtml", "<html><head><title>Dördüncü</title></head><body>$body</body></html>")
            }
            val book = EpubParser.parse(file)!!
            assertEquals(
                listOf("Birinci Bölüm", "İkinci", "", "Dördüncü"),
                book.chapters.map { it.title },
            )
        } finally {
            file.delete()
        }
    }

    // --- Paragraflar: metin hangi etiketle kurulmuş olursa olsun bir kez ---

    private fun paragraphs(body: String): List<String> =
        withEpub(chapters = listOf(body)) { EpubParser.parse(it)?.chapters?.firstOrNull()?.paragraphs.orEmpty() }

    @Test
    fun divMetniBaslikVarkenKaybolmaz() {
        assertEquals(
            listOf("Bölüm 1", "Uzun bir metin.", "İkinci metin."),
            paragraphs("<h2>Bölüm 1</h2><div>Uzun <i>bir</i> metin.</div><div><span>İkinci metin.</span></div>"),
        )
    }

    @Test
    fun icIcePVeListeBirKez() {
        assertEquals(
            listOf("Alıntı metni.", "Birinci madde", "Alt madde", "Son"),
            paragraphs(
                "<blockquote><p>Alıntı metni.</p></blockquote>" +
                    "<ul><li><p>Birinci madde</p><ul><li>Alt madde</li></ul></li></ul><p>Son</p>",
            ),
        )
    }

    @Test
    fun blokArasindakiAcikYaziSirasinda() {
        assertEquals(
            listOf("Önce", "Paragraf", "sonra devam", "Hücre bir", "Hücre iki", "Altıncı başlık"),
            paragraphs(
                "Önce<p>Paragraf</p>sonra <b>devam</b>" +
                    "<table><tr><td>Hücre bir</td><td>Hücre iki</td></tr></table><h6>Altıncı başlık</h6>",
            ),
        )
    }

    @Test
    fun satirSonuVeSayfaNumarasi() {
        assertEquals(
            listOf("Bir satır öteki satır", "Devam eden cümle."),
            paragraphs(
                "<p>Bir satır<br/>öteki\n   satır</p>" +
                    "<p>Devam <span epub:type=\"pagebreak\" id=\"p12\">12</span>eden cümle.</p>",
            ),
        )
    }

    /** Boş sayfa işareti çoğu kitapta kendi kapanıyor; ardındaki kısa söz gitmesin. */
    @Test
    fun kendiKapananSayfaIsaretiMetniGoturmez() {
        assertEquals(
            listOf("Evet.", "Dedi ki gel.", "Son cümle"),
            paragraphs(
                "<p><span epub:type=\"pagebreak\" id=\"p1\"/>Evet.</p>" +
                    "<p>Dedi ki <span role=\"doc-pagebreak\" id=\"p2\"/>gel.</p>" +
                    "<div epub:type=\"pagebreak\" id=\"p3\"/><p>Son <a id=\"x\"/>cümle</p>",
            ),
        )
    }

    @Test
    fun resimYerindeVeYoluDogru() {
        val found = paragraphs(
            "<p>Önceki yazı</p><div><img src=\"../images/a+b%20c.jpg\"/></div>" +
                "<p>Yazı <img src=\"x.png\"/> sürüyor</p>",
        )
        assertEquals(
            listOf("Önceki yazı", null, "Yazı sürüyor", null),
            found.map { p -> p.takeIf { EpubParser.imagePath(it) == null } },
        )
        assertEquals(
            listOf("EPUB/images/a+b c.jpg", "EPUB/text/x.png"),
            found.mapNotNull(EpubParser::imagePath),
        )
    }

    // --- Kapak ---

    @Test
    fun svgKapakGercekResminOnuneGecmez() {
        val bytes = withEpub(
            chapters = listOf("<p>Bir paragraf.</p>"),
            manifest = """<item id="cover" href="cover.svg" properties="cover-image" media-type="image/svg+xml"/>
                <item id="kapak" href="images/front.jpg" media-type="image/jpeg"/>""",
            extra = mapOf("EPUB/cover.svg" to "<svg/>", "EPUB/images/front.jpg" to "JPEG"),
        ) { EpubParser.coverBytes(it) }
        assertEquals("JPEG", bytes?.let { String(it) })
    }

    // --- Yön ---

    @Test
    fun yonCogunluktan() {
        fun rtl(vararg text: String) = EpubParser.isRightToLeft(listOf(EpubChapter("", text.toList())))
        assertEquals(false, rtl("Türkçe bir kitap, içinde بسم الله geçiyor ve sürüyor."))
        assertEquals(true, rtl("ذهب الولد إلى المدرسة (school) في الصباح"))
        assertEquals(false, rtl("* * *", "12"))
    }

    private fun <T> withEpub(
        chapters: List<String>,
        manifest: String = "",
        extra: Map<String, String> = emptyMap(),
        block: (File) -> T,
    ): T {
        val file = File.createTempFile("kitap", ".epub")
        try {
            ZipOutputStream(file.outputStream()).use { zip ->
                fun put(name: String, text: String) {
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(text.toByteArray())
                    zip.closeEntry()
                }
                put(
                    "META-INF/container.xml",
                    """<?xml version="1.0"?><container><rootfiles><rootfile full-path="EPUB/content.opf"/></rootfiles></container>""",
                )
                val items = chapters.indices.joinToString("") {
                    """<item id="c$it" href="text/c$it.xhtml" media-type="application/xhtml+xml"/>"""
                }
                val spine = chapters.indices.joinToString("") { """<itemref idref="c$it"/>""" }
                put(
                    "EPUB/content.opf",
                    """<?xml version="1.0"?><package><metadata><dc:title>Kitap</dc:title></metadata>
                    <manifest>$manifest$items</manifest><spine>$spine</spine></package>""",
                )
                chapters.forEachIndexed { i, body -> put("EPUB/text/c$i.xhtml", "<html><body>$body</body></html>") }
                extra.forEach { (name, text) -> put(name, text) }
            }
            return block(file)
        } finally {
            file.delete()
        }
    }
}
