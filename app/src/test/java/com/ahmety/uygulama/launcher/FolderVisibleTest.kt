package com.ahmety.uygulama.launcher

import com.ahmety.uygulama.feature.gestures.FreePlacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderVisibleTest {
    // Kullanıcının gördüğü hata: iki simge birleşince klasör ekranda çıkmıyordu.
    @Test fun birlesenKlasorKayittanSonraGorunur() {
        val start = listOf(HomeItem("a", FreePlacement.Spot(0, 0), page = 1), HomeItem("b", FreePlacement.Spot(1, 0), page = 1))
        val withFolder = HomeFolders.create(start, 1, FreePlacement.Spot(2, 0))
        val merged = HomeFolders.merge(HomeFolders.merge(withFolder, "b", "klasor:1"), "a", "klasor:1")
        val back = HomeCodec.decode(HomeCodec.encode(merged))
        val shown = HomePages.itemsOn(HomeFolders.visible(back, setOf("a", "b")), 1)
        val folder = shown.single()
        assertTrue(folder.isFolder)
        assertEquals(listOf("b", "a"), folder.children.map { it.pkg })
    }

    @Test fun kaldirilanUygulamaKlasordenSuzulur() {
        val f = HomeItem("klasor:1", children = listOf(HomeItem("a"), HomeItem("b")))
        assertEquals(listOf("a"), HomeFolders.visible(listOf(f), setOf("a")).single().children.map { it.pkg })
        // Elle kurulan klasör boşalsa da görünür kalıyor.
        assertTrue(HomeFolders.visible(listOf(f), emptySet()).single().children.isEmpty())
    }
}
