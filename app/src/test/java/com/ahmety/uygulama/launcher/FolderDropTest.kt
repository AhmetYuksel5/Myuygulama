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

    @Test fun ikiSimgeKlasorOlurUcuncusuIcineGirer() {
        val one = HomeFolders.merge(listOf(HomeItem("x"), HomeItem("y"), HomeItem("z")), "x", "y")
        val folder = one.single { it.isFolder }
        assertEquals(listOf("y", "x"), folder.children.map { it.pkg })
        val two = HomeFolders.merge(one, "z", folder.pkg)
        assertTrue(two.single().children.map { it.pkg } == listOf("y", "x", "z"))
    }
}
