package com.ahmety.uygulama.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class FolderPageTest {
    @Test fun mergeKeepsTargetPage() {
        val items = HomeFolders.create(listOf(HomeItem("a", page = 1), HomeItem("b", page = 0)), 1, null)
        val out = HomeFolders.merge(HomeFolders.merge(items, "b", "klasor:1"), "a", "klasor:1")
        val folder = out.single { it.isFolder }
        assertEquals(1, folder.page)
        assertEquals(listOf(1, 1), folder.children.map { it.page })
    }

    @Test fun takeOutAndDissolveUseFolderPage() {
        val start = HomeFolders.create(listOf(HomeItem("a", page = 2), HomeItem("b", page = 0)), 2, null)
        val merged = HomeFolders.merge(HomeFolders.merge(start, "a", "klasor:1"), "b", "klasor:1")
        val fid = merged.single { it.isFolder }.pkg
        assertEquals(2, HomeFolders.takeOut(merged, "b", null).single { it.pkg == "b" }.page)
        assertEquals(listOf(2, 2), HomeFolders.dissolve(merged, fid).map { it.page })
    }
}
