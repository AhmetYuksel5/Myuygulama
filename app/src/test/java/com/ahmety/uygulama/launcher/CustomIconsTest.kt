package com.ahmety.uygulama.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class CustomIconsTest {
    @Test
    fun encodeDecodeRoundTrip() {
        val map = mapOf("a.b" to CustomIcon.Image("a.b_1"), "c.d" to CustomIcon.OtherApp("e.f"))
        assertEquals(map, CustomIcons.decode(CustomIcons.encode(map)))
    }

    @Test
    fun brokenLinesSkipped() {
        assertEquals(mapOf("x" to CustomIcon.OtherApp("y")), CustomIcons.decode("bozuk\nx\tp:y\nz\tq:w\n\tf:1"))
        assertEquals(emptyMap<String, CustomIcon>(), CustomIcons.decode(null))
    }
}
