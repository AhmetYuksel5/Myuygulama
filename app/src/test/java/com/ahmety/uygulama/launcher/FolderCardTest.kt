package com.ahmety.uygulama.launcher

import com.ahmety.uygulama.feature.gestures.FreePlacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderCardTest {
    private fun folder() = HomeFolders.merge(listOf(HomeItem("x"), HomeItem("y"), HomeItem("z")), "x", "y")
        .let { HomeFolders.merge(it, "z", it.single { f -> f.isFolder }.pkg) }

    // Kart içinde öğe başka öğenin üstüne bırakılınca yerleri değişiyor.
    @Test fun yerDegistirir() {
        val items = folder()
        val id = items.single { it.isFolder }.pkg
        val after = HomeFolders.swap(items, id, "y", "z").single { it.isFolder }
        assertEquals(listOf("z", "x", "y"), after.children.map { it.pkg })
    }

    // Dışarı çıkan öğe bırakılan yere konuyor; tek öğe kalan klasör dağılıyor.
    @Test fun disariCikarVeDagilir() {
        val spot = FreePlacement.Spot(right = 10, bottom = 20)
        val one = HomeFolders.takeOut(folder(), "z", spot)
        assertEquals(spot, one.single { it.pkg == "z" }.spot)
        val two = HomeFolders.takeOut(one, "x", null)
        assertTrue(two.none { it.isFolder })
    }
}
