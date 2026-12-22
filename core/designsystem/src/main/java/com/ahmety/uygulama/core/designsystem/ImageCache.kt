package com.ahmety.uygulama.core.designsystem

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.File

/**
 * Küçültülmüş görsellerin durduğu klasör.
 *
 * Kaydedilen sayfaların önizlemesi ve kitap kapakları aynı işi yapıyordu;
 * iki ayrı yerde aynı elli satır duruyordu. Klasör adı ve ölçüler dışarıdan
 * geliyor, gerisi ortak.
 *
 * Kayıtlar veritabanına girmiyor: kaynak silinirse dosya da gidiyor, ikinci
 * telefona taşınacak bir şey de değil — orada yeniden üretilir.
 */
class ImageCache(
    context: Context,
    folder: String,
    private val maxEdge: Int = 800,
    private val quality: Int = 75,
) {

    private val dir: File by lazy {
        File(context.filesDir, folder).apply { mkdirs() }
    }

    fun fileFor(key: Long): File? = pathFor(key).takeIf { it.exists() }

    fun load(key: Long): Bitmap? {
        val file = fileFor(key) ?: return null
        return runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
    }

    /** Ham baytları küçültüp kaydeder. Başarısız olursa yarım dosya bırakmıyor. */
    fun save(key: Long, bytes: ByteArray): Boolean = runCatching {
        val source = decode(bytes) ?: return@runCatching false
        val ready = flatten(upright(downscale(source), bytes))
        pathFor(key).outputStream().use { out ->
            ready.compress(Bitmap.CompressFormat.JPEG, quality, out)
        }
        if (ready !== source) source.recycle()
        ready.recycle()
        true
    }.getOrElse {
        runCatching { pathFor(key).delete() }
        false
    }

    /**
     * Açarken küçültüyor: telefonla çekilmiş bir kapak tam boyda açılınca 200 MB'a
     * varıyor ve kapak hiç kaydedilmiyordu.
     */
    private fun decode(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxEdge)
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    /** Dik çekilen fotoğrafın yönü dosyada ayrı yazıyor; bakılmayınca kapak yan yatıyordu. */
    private fun upright(source: Bitmap, bytes: ByteArray): Bitmap {
        val degrees = runCatching {
            when (ExifInterface(bytes.inputStream()).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)
        if (degrees == 0f) return source
        val turn = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, turn, true)
    }

    /** JPEG saydamlık tutmuyor: saydam yerler siyah çıkıyordu, altına beyaz konuyor. */
    private fun flatten(source: Bitmap): Bitmap {
        if (!source.hasAlpha()) return source
        val flat = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        Canvas(flat).apply {
            drawColor(Color.WHITE)
            drawBitmap(source, 0f, 0f, null)
        }
        return flat
    }

    fun delete(key: Long) {
        runCatching { pathFor(key).delete() }
    }

    private fun downscale(source: Bitmap): Bitmap {
        val longest = maxOf(source.width, source.height)
        if (longest <= maxEdge) return source
        val ratio = maxEdge.toFloat() / longest
        return Bitmap.createScaledBitmap(
            source,
            (source.width * ratio).toInt().coerceAtLeast(1),
            (source.height * ratio).toInt().coerceAtLeast(1),
            true,
        )
    }

    private fun pathFor(key: Long): File = File(dir, "$key.jpg")
}

/** Kısa yol: uzun kenar [maxEdge]'in altına inmeden kaç kat küçük açılabilir (ikinin kuvveti). */
internal fun sampleSize(width: Int, height: Int, maxEdge: Int): Int {
    val longest = maxOf(width, height)
    var sample = 1
    while (longest / (sample * 2) >= maxEdge) sample *= 2
    return sample
}
