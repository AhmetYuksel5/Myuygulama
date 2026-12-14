package com.ahmety.uygulama.launcher

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoveZoneTest {
    @Test fun icindeki_nokta() = assertTrue(RemoveZone.contains(100f, 1900f, 40f, 1850f, 1040f, 2050f))
    @Test fun sinir_icerde() = assertTrue(RemoveZone.contains(40f, 1850f, 40f, 1850f, 1040f, 2050f))
    @Test fun ustteki_nokta() = assertFalse(RemoveZone.contains(100f, 1800f, 40f, 1850f, 1040f, 2050f))
    @Test fun kenardaki_nokta() = assertFalse(RemoveZone.contains(10f, 1900f, 40f, 1850f, 1040f, 2050f))
    @Test fun olculmemis_alan() = assertFalse(RemoveZone.contains(0f, 0f, 0f, 0f, 0f, 0f))
}
