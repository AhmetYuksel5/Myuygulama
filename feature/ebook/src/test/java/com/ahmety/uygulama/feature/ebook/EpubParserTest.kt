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
}
