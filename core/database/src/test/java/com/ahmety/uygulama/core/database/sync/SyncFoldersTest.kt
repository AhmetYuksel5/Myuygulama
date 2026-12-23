package com.ahmety.uygulama.core.database.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SyncFoldersTest {

    private val device = "1b9d6bcd-bbfd-4b2d-9b5d-ab8dfbbd4bed"

    @Test
    fun `ad kurulup geri okunuyor`() {
        assertEquals(device, SyncFolders.log(device, 0L))
        assertEquals("$device-dosya", SyncFolders.files(device, 0L))
        val log = SyncFolders.log(device, 1734000000000L)
        val files = SyncFolders.files(device, 1734000000000L)
        assertEquals(device, SyncFolders.owner(log))
        assertEquals(device, SyncFolders.owner(files))
        assertEquals(1734000000000L, SyncFolders.stamp(log))
        assertEquals(1734000000000L, SyncFolders.stamp(files))
        assertEquals(0L, SyncFolders.stamp("$device-dosya"))
        assertFalse(SyncFolders.isFiles(log))
        assertTrue(SyncFolders.isFiles(files))
    }

    @Test
    fun `her cihazin yalniz son klasoru okunuyor`() {
        val folders = listOf(device, "${device}_100", "${device}_90", "$device-dosya", "b", "b_7-dosya", "b-dosya")
        assertEquals(
            setOf("${device}_100", "$device-dosya", "b", "b_7-dosya"),
            SyncFolders.latest(folders).toSet(),
        )
    }

    @Test
    fun `yol degisince gecmis yeniden gidiyor`() {
        assertEquals(ExportPlan(true, true, false), planExport(null, null, "LAN", "k"))
        assertEquals(ExportPlan(false, false, false), planExport("LAN", "k", "LAN", "k"))
        assertEquals(ExportPlan(true, false, false), planExport("LAN", "k", "GITHUB:a/b", "k"))
        // Anahtar değiştiyse eski klasör karşıda açılmıyor: ikisi de yeni.
        assertEquals(ExportPlan(true, true, true), planExport("LAN", "k", "LAN", "k2"))
    }

    @Test
    fun `yarim dosyayi genis dosya kapsiyor`() {
        val all = listOf(1L to 10L, 1L to 20L, 21L to 30L)
        assertTrue(coveredByOther(1L to 10L, all))
        assertFalse(coveredByOther(1L to 20L, all))
        assertFalse(coveredByOther(21L to 30L, all))
    }

    @Test
    fun `yarim kalan dosya yeniden yaziliyor`() {
        val directory = Files.createTempDirectory("senkron").toFile()
        try {
            val file = File(directory, "000000001-000000002.bin")
            file.writeBytes(byteArrayOf(1))
            assertTrue(writeWhole(file, byteArrayOf(1, 2, 3)))
            assertEquals(3, file.readBytes().size)
            // Aynı boydaki dosyaya dokunulmuyor.
            assertTrue(writeWhole(file, byteArrayOf(9, 9, 9)))
            assertEquals(1.toByte(), file.readBytes()[0])
            assertEquals(1, directory.listFiles()?.size)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun `kayit kaynagi ile dosya adi ayni kokte bulusuyor`() {
        val path = "/data/user/0/com.ahmety.uygulama/files/kitaplar/kitap_12"
        assertEquals("kitap_12", assetBase("$path.json"))
        assertEquals("kitap_12", assetBase("pdf:$path.pdf"))
        assertEquals("kitap_12", assetBase("kitap_12.epub"))
        assertEquals("film", assetBase("film"))
    }

    @Test
    fun `önceki dosya gelmediyse beklenir, bir hafta sonra vazgeçilir`() {
        val day = 24L * 60 * 60 * 1000
        assertTrue(waitsForEarlier(afterSeq = 500, applied = 0, createdAt = 0, now = day))
        assertFalse(waitsForEarlier(afterSeq = 500, applied = 500, createdAt = 0, now = day))
        assertFalse(waitsForEarlier(afterSeq = 0, applied = 0, createdAt = 0, now = day))
        // Eski sürümün dosyasında alan yok.
        assertFalse(waitsForEarlier(afterSeq = null, applied = 0, createdAt = 0, now = day))
        assertFalse(waitsForEarlier(afterSeq = 500, applied = 0, createdAt = 0, now = 8 * day))
    }
}
