package com.ahmety.uygulama.launcher

import com.ahmety.uygulama.feature.gestures.FreePlacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderCardTest {
    private fun folder() = HomeFolders.create(listOf(HomeItem("x"), HomeItem("y"), HomeItem("z")), 0, null)
        .let { l -> listOf("x", "y", "z").fold(l) { acc, id -> HomeFolders.merge(acc, id, "klasor:1") } }

    // Kart içinde öğe başka öğenin üstüne bırakılınca yerleri değişiyor.
    @Test fun yerDegistirir() {
        val items = folder()
        val id = items.single { it.isFolder }.pkg
        val after = HomeFolders.swap(items, id, "y", "z").single { it.isFolder }
        assertEquals(listOf("x", "z", "y"), after.children.map { it.pkg })
    }

    // Dışarı çıkan öğe bırakılan yere konuyor; boşalan klasör elle kaldırılana dek duruyor.
    @Test fun disariCikarVeDagilir() {
        val spot = FreePlacement.Spot(right = 10, bottom = 20)
        val one = HomeFolders.takeOut(folder(), "z", spot)
        assertEquals(spot, one.single { it.pkg == "z" }.spot)
        val two = HomeFolders.takeOut(HomeFolders.takeOut(one, "x", null), "y", null)
        assertTrue(two.single { it.isFolder }.children.isEmpty())
    }
}
