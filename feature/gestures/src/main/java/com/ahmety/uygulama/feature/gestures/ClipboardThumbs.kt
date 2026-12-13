package com.ahmety.uygulama.feature.gestures

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Pano panelindeki görsel küçük resimleri, gösterilecekleri kutunun piksel
 * boyunda üretir.
 *
 * Neden: önceki yol `loadThumbnail(uri, 240×240)` idi. O çağrı resmi kutuya
 * SIĞDIRIYOR; 1080×2400 ekran görüntüsü 108×240 dönüyordu. Hücre ise
 * ~300×236 piksel ve CENTER_CROP genişliği doldurmak için o 108 pikseli
 * neredeyse üç kat büyütüyordu: fotoğraflar bulanık görünüyordu.
 * Burada resim kutuyu DOLDURACAK kadar büyük çözülüyor, sonra tam kutu
 * boyuna süzgeçle küçültülüp kırpılıyor; ImageView onu 1:1 gösteriyor.
 */
internal object ClipboardThumbs {

    /**
     * Kaynağın kısa kenarı bölündükten sonra hedefin uzun kenarından küçük
     * kalmayacak en büyük 2'nin kuvveti. Kısa/uzun karşılaştırması kasıtlı:
     * EXIF dönüşü genişlikle yüksekliği yer değiştirse de resim yine yeter.
     */
    fun coverSampleSize(srcW: Int, srcH: Int, targetW: Int, targetH: Int): Int {
        if (srcW <= 0 || srcH <= 0 || targetW <= 0 || targetH <= 0) return 1
        val srcShort = minOf(srcW, srcH)
        val need = max(targetW, targetH)
        var sample = 1
        while (srcShort / (sample * 2) >= need) sample *= 2
        return sample
    }

    /**
     * Şeritte [visible] kadar hücre (ör. 4,5) görünecek hücre eni. Her hücre
     * kendi boşluğuyla birlikte sayılıyor; böylece kesirli kısım soldaki
     * yarım resim olarak görünüyor, kaydırılabildiği yazısız anlaşılıyor.
     */
    fun stripCellWidth(availablePx: Int, gapPx: Int, visible: Float): Int {
        if (availablePx <= 0 || visible <= 0f) return 1
        return (availablePx / visible - gapPx).toInt().coerceAtLeast(1)
    }

    /** Resmi [targetW]×[targetH] piksel kutuyu dolduracak biçimde, ortadan kırparak üretir. */
    fun decodeCover(context: Context, uri: Uri, targetW: Int, targetH: Int): Bitmap? = runCatching {
        if (targetW <= 0 || targetH <= 0) return null
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            // Yazılım belleği: donanım bitmap'i Canvas'a çizilemiyor.
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSampleSize(coverSampleSize(info.size.width, info.size.height, targetW, targetH))
        }
        val scale = max(targetW / decoded.width.toFloat(), targetH / decoded.height.toFloat())
        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val matrix = Matrix().apply {
            setScale(scale, scale)
            postTranslate(
                ((targetW - decoded.width * scale) / 2f).roundToInt().toFloat(),
                ((targetH - decoded.height * scale) / 2f).roundToInt().toFloat(),
            )
        }
        Canvas(out).drawBitmap(decoded, matrix, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        decoded.recycle()
        out
    }.getOrNull()
}
