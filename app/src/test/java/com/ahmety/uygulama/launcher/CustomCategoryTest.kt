package com.ahmety.uygulama.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class CustomCategoryTest {
    @Test fun kayitGidipGeliyor() {
        val list = listOf(CustomCategory("o1", "İş"), CustomCategory("o2", "Banka ve fatura"))
        assertEquals(list, CustomCategories.decode(CustomCategories.encode(list)))
        val map = mapOf("com.a" to "o1", "com.b" to "o2")
        assertEquals(map, CustomCategories.decodeMap(CustomCategories.encodeMap(map)))
    }

    // Silinen kategorinin kimliği yeniye geçmesin: eski atamalar yeni kategoriye düşmesin.
    @Test fun yeniKimlikEnBuyuktenSonra() {
        assertEquals("o4", CustomCategories.newId(listOf(CustomCategory("o3", "x"), CustomCategory("o1", "y"))))
        assertEquals("o1", CustomCategories.newId(emptyList()))
    }

    @Test fun adTemizleniyor() = assertEquals("a b", CustomCategories.cleanName("  a\tb\n"))

    @Test fun seritSirasi() {
        val keys = CustomCategories.railKeys(
            listOf(AppCategory.SOCIAL, AppCategory.FINANCE),
            setOf(AppCategory.FINANCE),
            listOf(CustomCategory("o1", "İş")),
        )
        assertEquals(listOf("ALL", "SOCIAL", "c:o1"), keys)
    }
}
