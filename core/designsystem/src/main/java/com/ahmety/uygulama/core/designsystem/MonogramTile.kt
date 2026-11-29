package com.ahmety.uygulama.core.designsystem

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp

/**
 * Bir öğenin görseli; yoksa yerine geçen renkli karo.
 *
 * Kaydedilen sayfaların yarısında kapak resmi çıkmıyor — sayfa etiket
 * koymamış ya da resim indirilememiş. Boş bırakınca liste bozuk görünüyor:
 * gri delikler "yüklenemedi" diye okunuyor. Onun yerine kaynağın adından
 * türeyen bir degrade ve baş harf konuyor.
 *
 * Renk adın karma değerinden geliyor, yani aynı site her zaman aynı renk:
 * bir süre sonra yazıyı okumadan kaynağı renginden tanıyorsun.
 */
@Composable
fun MonogramTile(
    seed: String,
    label: String,
    image: ImageBitmap?,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.small,
) {
    Box(modifier = modifier.clip(shape)) {
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            return@Box
        }

        val base = MerkezPalette.colorFor(seed)
        val brush = remember(base) {
            Brush.linearGradient(
                colors = listOf(base, base.copy(alpha = 0.55f).compositeOver(Color.Black)),
                start = Offset.Zero,
                end = Offset.Infinite,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(brush),
            contentAlignment = Alignment.BottomStart,
        ) {
            // Hardal gibi açık tohumlarda beyaz harf 2:1'e düşüyordu
            // (okunmuyor); açık zeminde koyu mürekkep kullanılıyor.
            val ink = if (base.luminance() > 0.5f) {
                Color(MerkezTokens.Light.onSurface).copy(alpha = 0.80f)
            } else {
                Color.White.copy(alpha = 0.85f)
            }
            Text(
                text = label.trim().take(1).uppercase(MerkezFormat.TR),
                style = MaterialTheme.typography.headlineMedium,
                color = ink,
                modifier = Modifier.padding(start = 8.dp, bottom = 2.dp),
            )
        }
    }
}
