package com.ahmety.uygulama.feature.gestures

import org.junit.Assert.assertEquals
import org.junit.Test

class SpokenTextTest {
    private fun check(raw: String, want: String) = assertEquals(want, SpokenText.tidy(raw))

    @Test fun kisaSozdeNoktaYok() {
        check("Tamam.", "Tamam")
        check(" Yarın görüşürüz. ", "Yarın görüşürüz")
        check("Tamam yarın gelirim.", "Tamam yarın gelirim")
        check("Şey...", "Şey")
    }

    @Test fun dortKelimedeNoktaKaliyor() = check("Yarın sabah onda gelirim.", "Yarın sabah onda gelirim.")

    @Test fun soruUnlemVeKisaltmaKaliyor() {
        check("Geldin mi?", "Geldin mi?")
        check("Harika!", "Harika!")
        check("Örnek A.Ş.", "Örnek A.Ş.")
        check("Elma, armut vb.", "Elma, armut vb.")
        check("...", "...")
    }
}
