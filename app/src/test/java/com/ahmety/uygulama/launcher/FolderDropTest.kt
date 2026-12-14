package com.ahmety.uygulama.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderDropTest {
    private val centers = listOf(HomeFolders.Center("a", 0f, 0f), HomeFolders.Center("b", 100f, 0f))

    @Test fun yakinMerkezHedefOlur() = assertEquals("b", HomeFolders.dropTarget(90f, 5f, centers, 45f))

    // Simgeler arasındaki boşluğa bırakmak klasör kurmamalı, normal taşıma olmalı.
    @Test fun arayaBirakmakHedefsiz() = assertNull(HomeFolders.dropTarget(50f, 0f, centers, 45f))

    // Simge simgenin üstüne bırakılınca klasör kurulmuyor; yalnız var olan klasöre giriyor.
    @Test fun simgeSimgeyeKlasorKurmazKlasoreGirer() {
        val start = listOf(HomeItem("x"), HomeItem("y"))
        assertEquals(start, HomeFolders.merge(start, "x", "y"))
        val withFolder = HomeFolders.create(start, 0, null)
        val folder = withFolder.single { it.isFolder }
        assertTrue(folder.children.isEmpty())
        val two = HomeFolders.merge(HomeFolders.merge(withFolder, "x", folder.pkg), "y", folder.pkg)
        assertEquals(listOf("x", "y"), two.single().children.map { it.pkg })
    }

    // Boş klasör kaydedilip okununca kaybolmasın.
    @Test fun bosKlasorKayittanSonraKalir() {
        val items = HomeFolders.create(listOf(HomeItem("x")), 0, null)
        val back = HomeCodec.decode(HomeCodec.encode(items))
        assertTrue(back.any { it.isFolder && it.children.isEmpty() })
    }
}
