package com.ahmety.uygulama.feature.gestures

import org.junit.Assert.assertEquals
import org.junit.Test

class ClipboardThumbsTest {

    @Test
    fun sampleSizeKeepsThumbnailAtLeastAsLargeAsTheCell() {
        // 1080×2400 ekran görüntüsü, ~300×236 piksellik hücre: yarıya inince
        // kısa kenar 540 kalıyor (≥ 300), dörtte birde 270'e düşerdi.
        assertEquals(2, ClipboardThumbs.coverSampleSize(1080, 2400, 300, 236))
        // Şerit hücresi (~176×154 piksel) için 4 kat küçültme yeter: 270 ≥ 176.
        assertEquals(4, ClipboardThumbs.coverSampleSize(1080, 2400, 176, 154))
        // Kaynak zaten küçükse büyütme/küçültme yok.
        assertEquals(1, ClipboardThumbs.coverSampleSize(200, 200, 300, 236))
        assertEquals(1, ClipboardThumbs.coverSampleSize(0, 0, 300, 236))
    }

    @Test
    fun stripCellWidthShowsFourAndAHalfCells() {
        // 946 px şerit, 17 px boşluk: 946 / 4,5 − 17 = 193 px'lik hücre.
        val w = ClipboardThumbs.stripCellWidth(946, 17, 4.5f)
        assertEquals(193, w)
        // 4 tam hücre + boşlukları sığıyor, beşincinin yalnız bir kısmı görünüyor.
        val four = 4 * (w + 17)
        assertEquals(true, four < 946 && four + w + 17 > 946)
        assertEquals(1, ClipboardThumbs.stripCellWidth(0, 17, 4.5f))
    }
}
