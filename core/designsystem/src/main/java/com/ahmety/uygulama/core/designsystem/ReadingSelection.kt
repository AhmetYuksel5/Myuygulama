package com.ahmety.uygulama.core.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.text.TextLayoutResult
import com.ahmety.uygulama.core.model.HighlightColor

/** Ekrandaki bir paragrafın yerleşimi; parmağın hangi paragrafta olduğunu bulmak için. */
internal class ParagraphSlot {
    var layout: TextLayoutResult? = null
    var coords: LayoutCoordinates? = null
}

/**
 * Okuma ekranının tek seçimi.
 *
 * Seçim eskiden her paragrafın kendi durumuydu: iki paragrafa yayılan bir
 * seçim mümkün değildi, parmak alttaki paragrafa geçince seçim ilkinin
 * sonuna yapışıyordu. Şimdi ekran başına bir tane; uçlar (paragraf, karakter)
 * olarak tutuluyor ve her paragraf yalnız kendine düşen kısmı boyuyor.
 */
@Stable
class ReadingSelectionState internal constructor(internal val items: List<ItalicText?>) {

    /** Her öğenin düz (etiketsiz) metni; resimler null. */
    val texts: List<String?> = items.map { it?.text }

    /** Yalnız kelimeler: tutamaklar bunu oynatıyor. */
    internal var words by mutableStateOf<DocRange?>(null)
        private set

    /** Boyanan, kutuya giden ve kaydedilen aralık: kelimeler + dengeli tırnak/parantez. */
    internal var range by mutableStateOf<DocRange?>(null)
        private set

    /** Uzun basılan kelime; sürükleme sürerken. */
    internal var anchor by mutableStateOf<DocRange?>(null)
    internal var handles by mutableStateOf(false)
    internal var draggingHandle by mutableStateOf<SelectionHandle?>(null)

    /** Çift dokunuşla seçilip üçüncü dokunuşu bekleyen kelime. */
    internal var pending by mutableStateOf<DocRange?>(null)

    /** Sürüklenen satır (paragraf, satır): titremeye karşı. */
    internal var dragLine: Pair<Int, Int>? = null

    internal val slots = HashMap<Int, ParagraphSlot>()

    /**
     * Seçim değişince önizlemeyi güncelleyen geri çağırma. Tutamak
     * sürüklemesi artık paragrafta değil listenin üstünde
     * ([selectionHandles]) yakalanıyor; önizlemeyi paragraflar veriyor.
     */
    internal var onPreview: ((String?) -> Unit)? = null

    /**
     * Kutuya en son gönderilen seçimin ya da açılan işaretin yeri.
     *
     * Ekran bunu kaydın yanına koyuyor; işaret sonra yalnız orada boyanıyor.
     * Geri çağırmanın imzası değişmesin diye ayrı bir alan.
     */
    var lastPlace: DocRange? = null
        internal set

    private var marksKey: Map<String, HighlightColor>? = null
    private var placesKey: Map<String, List<DocRange>>? = null
    private var placeColorsKey: Map<String, Map<DocRange, HighlightColor>>? = null
    private var marksValue: List<List<MarkSpan<HighlightColor>>> = emptyList()

    /** Seçim var mı. */
    val active: Boolean get() = range != null

    /** Kaydedilmiş işaretlerin paragraflardaki yerleri; haritalar değişmedikçe bir kez. */
    internal fun marks(
        colors: Map<String, HighlightColor>,
        places: Map<String, List<DocRange>>,
        placeColors: Map<String, Map<DocRange, HighlightColor>> = emptyMap(),
    ): List<List<MarkSpan<HighlightColor>>> {
        if (marksKey !== colors || placesKey !== places || placeColorsKey !== placeColors) {
            // Son güvence: bu hesap çizim sırasında yapılıyor; kayıtlı bir
            // yerdeki beklenmedik bir tutarsızlık sayfayı her açılışta
            // çökertmesin, en kötü işaretler boyanmadan görünsün.
            marksValue = runCatching { markRanges(texts, colors, places, placeColors) }
                .getOrElse { if (it is Error) throw it else emptyList() }
            marksKey = colors
            placesKey = places
            placeColorsKey = placeColors
        }
        return marksValue
    }

    /** İki noktadan seçimi kurar; aralık bir kez burada kelimeye oturtuluyor. */
    internal fun select(a: DocPos, b: DocPos) {
        val snapped = snapDocSelection(texts, a, b) ?: return
        words = snapped.words
        range = snapped.shown
    }

    /**
     * Tutamağı [pos]'a çeker. Uçlar birbirini geçemiyor: en az bir kelime
     * seçili kalıyor. Seçim değiştiyse true.
     */
    internal fun moveHandle(which: SelectionHandle, pos: DocPos): Boolean {
        val now = words ?: return false
        val text = texts.getOrNull(pos.para) ?: return false
        val before = range
        when (which) {
            SelectionHandle.Start -> {
                val word = wordNear(text, pos.offset, preferNext = true) ?: return false
                val start = DocPos(pos.para, word.first)
                if (start < now.end) {
                    select(start, now.end)
                } else {
                    // Son kelimeye kadar: tek kelime kalıyor.
                    val endText = texts[now.end.para] ?: return false
                    val last = wordNear(endText, now.end.offset - 1, preferNext = false) ?: return false
                    select(DocPos(now.end.para, last.first), now.end)
                }
            }
            SelectionHandle.End -> {
                val word = wordNear(text, pos.offset, preferNext = false) ?: return false
                val end = DocPos(pos.para, word.last + 1)
                if (end > now.start) {
                    select(now.start, end)
                } else {
                    val startText = texts[now.start.para] ?: return false
                    val first = wordNear(startText, now.start.offset, preferNext = true) ?: return false
                    select(now.start, DocPos(now.start.para, first.last + 1))
                }
            }
        }
        return range != before
    }

    /** Seçilen metin; boyanan aralığın kendisi, sonradan düzeltilmeden. */
    fun text(): String = range?.let { docText(texts, it) }.orEmpty()

    /** Seçimin geçtiği cümle (uzunsa çevresinden bir pencere). */
    fun context(): String {
        val r = range ?: return ""
        val (joined, s, e) = docTextWithin(texts, r)
        if (e <= s) return ""
        return contextAround(joined, s, e)
    }

    /** Seçimi bırakır; bir seçim vardıysa true. */
    fun clear(): Boolean {
        val had = range != null || pending != null
        words = null
        range = null
        anchor = null
        handles = false
        pending = null
        dragLine = null
        return had
    }

    /**
     * Ekrandaki bir noktanın metindeki yeri.
     *
     * Parmak paragrafların arasındaysa en yakın paragrafa tutunuyor; sürükleme
     * başka paragrafta başlamış olsa bile parmağın gerçekten üstünde durduğu
     * paragraf kullanılıyor.
     */
    internal fun locate(root: Offset): DocPos? {
        var best: Triple<Int, ParagraphSlot, Float>? = null
        slots.forEach { (index, slot) ->
            val c = slot.coords ?: return@forEach
            if (!c.isAttached || slot.layout == null) return@forEach
            val top = c.localToRoot(Offset.Zero).y
            val bottom = top + c.size.height
            val distance = when {
                root.y < top -> top - root.y
                root.y > bottom -> root.y - bottom
                else -> 0f
            }
            if (best == null || distance < best!!.third) best = Triple(index, slot, distance)
        }
        val (index, slot, _) = best ?: return null
        val c = slot.coords ?: return null
        val layout = slot.layout ?: return null
        val local = root - c.localToRoot(Offset.Zero)
        // Metnin son paragrafının altına (PDF metin görünümünde sayfanın
        // sonuna) inen parmak seçimi metnin sonunda bırakıyor; ilk
        // paragrafın üstü de başında. Seçim bir sayfadan ötekine geçmiyor:
        // eskiden son satırda parmağın x'ine göre rastgele bir kelimede kalıyordu.
        val text = texts.getOrNull(index)
        if (text != null) {
            val lastText = texts.indexOfLast { it != null }
            val firstText = texts.indexOfFirst { it != null }
            if (index == lastText && local.y > c.size.height) return DocPos(index, text.length)
            if (index == firstText && local.y < 0f) return DocPos(index, 0)
        }
        val line = dragLine?.takeIf { it.first == index }?.second
        val (offset, newLine) = stickyOffset(layout, local, line)
        dragLine = index to newLine
        return DocPos(index, offset)
    }
}

/**
 * Bölümün ya da makalenin seçim durumu. Paragraflar değişince (bölüm
 * değişti) seçim de sıfırlanıyor. Resim gibi metin olmayan öğeler null;
 * boş paragraflar da (makalede fazladan boş satır) null sayılıyor ve
 * çizilmiyor: iki paragraflık bir işaret aradaki boş paragraf yüzünden
 * yeniden bulunamıyordu.
 */
@Composable
fun rememberReadingSelection(paragraphs: List<String?>): ReadingSelectionState =
    remember(paragraphs) {
        ReadingSelectionState(
            paragraphs.map { raw -> raw?.takeIf { it.isNotBlank() }?.let(::extractItalics) },
        )
    }
