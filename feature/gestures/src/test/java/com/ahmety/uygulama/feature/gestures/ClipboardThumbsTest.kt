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
}
