package com.ahmety.uygulama.ui.sync

import org.junit.Assert.assertEquals
import org.junit.Test

class FolderNameTest {

    @Test
    fun `yalniz son klasor gorunuyor`() {
        assertEquals("Eşitleme", folderName("primary:Belgeler/Eşitleme"))
        assertEquals("Belgeler", folderName("primary:Belgeler"))
        assertEquals("Download", folderName("raw:/storage/emulated/0/Download"))
    }

    @Test
    fun `kok klasorun de adi var`() {
        assertEquals("Telefon belleği", folderName("primary:"))
        assertEquals("SD kart", folderName("1A2B-3C4D:"))
    }
}
