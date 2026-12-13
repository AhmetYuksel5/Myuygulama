package com.ahmety.uygulama.launcher

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * V11: homeIconGestures parmak kalkışını consume() sonrası changedToUp() ile
 * arıyor; Compose bu çağrıda tüketilmiş olayı "kalkış" saymıyor.
 */
class V11PointerConsumeTest {
    private fun up() = PointerInputChange(
        id = PointerId(0),
        uptimeMillis = 20,
        position = Offset(1f, 1f),
        pressed = false,
        previousUptimeMillis = 10,
        previousPosition = Offset(1f, 1f),
        previousPressed = true,
        isInitiallyConsumed = false,
    )

    @Test
    fun consumedUpIsNotSeenAsUp() {
        val change = up()
        assertTrue(change.changedToUp())
        change.consume()
        // Algılayıcıdaki sıra: önce consume, sonra changedToUp -> kalkış kaçıyor.
        assertFalse(change.changedToUp())
        assertTrue(change.changedToUpIgnoreConsumed())
    }
}
