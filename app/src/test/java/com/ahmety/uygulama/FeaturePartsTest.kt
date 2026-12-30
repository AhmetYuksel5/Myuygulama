package com.ahmety.uygulama

import com.ahmety.uygulama.ui.more.partsToRestore
import org.junit.Assert.assertEquals
import org.junit.Test

class FeaturePartsTest {
    @Test fun yalnizKapatirkenAcikOlanlarGeriGeliyor() = assertEquals(setOf("gelen"), partsToRestore(setOf("gelen"), listOf("gelen", "suren")))

    @Test fun hicbiriAcikDegildiyseHazirlar() {
        assertEquals(setOf("kopyala"), partsToRestore(null, listOf("kopyala")))
        assertEquals(setOf("kopyala"), partsToRestore(emptySet(), listOf("kopyala")))
    }
}
