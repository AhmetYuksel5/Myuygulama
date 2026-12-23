package com.ahmety.uygulama.core.lookup

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.material3.MaterialTheme
import com.ahmety.uygulama.core.designsystem.ColorPickerDialog
import com.ahmety.uygulama.core.designsystem.PendingHighlight
import com.ahmety.uygulama.core.designsystem.ReaderTheme
import com.ahmety.uygulama.core.designsystem.readerColorScheme
import com.ahmety.uygulama.core.model.HighlightColor

/**
 * Seçim kutusu ve arkasından açılan kelime kartı, tek parça.
 *
 * Ekran yalnız seçimi ([request]) ve o seçimin şimdiki rengini veriyor;
 * karşılık, soru ve kart [lookup] üzerinden kendiliğinden geliyor. Renk
 * seçilince ya da kutu kapanınca [lookup] temizleniyor — ekranın bunu
 * hatırlaması gerekmiyor.
 *
 * [onPick] ikinci parametre: bağlam cümlesi de kaydedilsin mi.
 *
 * @param theme okuyucunun teması. Pencereler (alt pencere, kart) ayrı bir
 *  pencerede açıldığı için çağıran okuma temasının içinde değilse uygulama
 *  renklerine dönüyordu; verilirse okuma şeması burada yeniden kurulur.
 *  Çağıran zaten `ReaderThemeProvider` içindeyse null bırakılabilir.
 */
@Composable
fun SelectionDialogs(
    request: PendingHighlight?,
    current: HighlightColor?,
    lookup: SelectionLookup,
    onPick: (HighlightColor, Boolean) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
    theme: ReaderTheme? = null,
) {
    if (theme != null) {
        // Sağlayıcının kendisi değil yalnız şeması: ReaderThemeProvider
        // tam ekran bir zemin çizer, burada okuyucunun üstüne ikinci bir
        // sayfa açardı.
        MaterialTheme(colorScheme = readerColorScheme(theme, MaterialTheme.colorScheme)) {
            SelectionDialogsContent(request, current, lookup, onPick, onRemove, onDismiss)
        }
    } else {
        SelectionDialogsContent(request, current, lookup, onPick, onRemove, onDismiss)
    }
}

@Composable
private fun SelectionDialogsContent(
    request: PendingHighlight?,
    current: HighlightColor?,
    lookup: SelectionLookup,
    onPick: (HighlightColor, Boolean) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    val gloss by lookup.gloss.collectAsState()
    val answer by lookup.answer.collectAsState()
    val detail by lookup.detail.collectAsState()

    request?.let { pending ->
        // Kutu açılır açılmaz karşılık soruluyor: kelimeyi işaretleyip
        // işaretlememe kararı buna bakılarak veriliyor.
        LaunchedEffect(pending) { lookup.lookUp(pending.word, pending.sentence) }

        ColorPickerDialog(
            request = pending,
            current = current,
            gloss = gloss,
            onRetry = { lookup.lookUp(pending.word, pending.sentence) },
            onDetail = { lookup.openDetail(pending.word, pending.sentence) },
            onAsk = { question -> lookup.ask(pending.word, pending.sentence, question) },
            answer = answer,
            onDismiss = {
                lookup.clear()
                onDismiss()
            },
            onPick = { color, keepContext ->
                lookup.clear()
                onPick(color, keepContext)
            },
            onRemove = {
                lookup.clear()
                onRemove()
            },
        )
    }

    detail?.let { card ->
        WordDetailDialog(
            detail = card,
            onMoreExamples = lookup::moreExamples,
            onRetry = lookup::retryDetail,
            onDismiss = lookup::closeDetail,
        )
    }
}
