package com.ahmety.uygulama.feature.ebook

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ahmety.uygulama.core.designsystem.DocRange
import com.ahmety.uygulama.core.designsystem.HighlightableParagraph
import com.ahmety.uygulama.core.designsystem.MerkezSizes
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.rememberReadingSelection
import com.ahmety.uygulama.core.designsystem.selectionHandles
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * PDF'in metin görünümü: sayfaların yazısı kitap gibi akıyor ve okuyucunun
 * yazı boyutuyla gösteriliyor.
 *
 * Kullanıcı küçük yazılı PDF'te yazıyı yakınlaştırmadan büyütmek istedi:
 * yakınlaştırınca satır ekrana sığmıyor, her satırda yana kaydırmak
 * gerekiyor. Burada satırlar ekran genişliğine göre yeniden kırılıyor.
 * Liste sayfa başına bir öğe; sayfa görünümüyle aynı liste durumu
 * kullanıldığı için iki görünüm arasında geçince aynı sayfada kalınıyor.
 * Seçim ve işaretleme kitaptakinin aynısı (paragraflar arası seçim dahil,
 * sayfa içinde: her sayfa ayrı yükleniyor, seçim sayfa sınırını geçmiyor,
 * sayfanın sonunda duruyor); işaretin yeri sayfa numarası ve paragrafla
 * saklanıyor.
 */
@Composable
internal fun PdfTextPages(
    state: PdfUiState,
    listState: LazyListState,
    viewModel: PdfReaderViewModel,
    fontSizeSp: Int,
    margin: Dp,
    topPadding: Dp,
    bottomPadding: Dp,
    onToggleChrome: () -> Unit,
    onSelection: (page: Int, text: String, context: String, place: DocRange?) -> Unit,
    onPreview: (String?) -> Unit,
) {
    // Kaldığın sayfa metin görünümünde de saklanıyor.
    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { viewModel.rememberPage(it) }
    }
    // Seçimi olan sayfa. Her sayfanın kendi seçimi var; yenisi başlayınca
    // ötekiler bırakılıyor, yoksa iki sayfada aynı anda iki seçim duruyordu.
    var selectedPage by remember { mutableStateOf<Int?>(null) }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = margin, end = margin, top = topPadding, bottom = bottomPadding),
    ) {
        items(state.sizes.size) { page ->
            val paragraphs by produceState<List<String>?>(null, page) { value = viewModel.pageText(page) }
            val loaded = paragraphs
            Column(verticalArrangement = Arrangement.spacedBy(MerkezSpacing.md)) {
                if (page > 0) HorizontalDivider(Modifier.padding(vertical = MerkezSpacing.sm))
                Text(
                    text = "${page + 1}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
                when {
                    loaded == null -> Box(Modifier.fillMaxWidth().height(160.dp), Alignment.Center) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(MerkezSizes.progressInline))
                    }
                    loaded.isEmpty() -> Text(
                        text = "Bu sayfada yazı yok",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                    else -> PdfTextPage(
                        page = page,
                        paragraphs = loaded,
                        marks = state.textMarks,
                        selectedPage = selectedPage,
                        onSelectionStart = { selectedPage = page },
                        fontSizeSp = fontSizeSp,
                        onToggleChrome = onToggleChrome,
                        onSelection = onSelection,
                        onPreview = onPreview,
                    )
                }
            }
        }
    }
}

@Composable
private fun PdfTextPage(
    page: Int,
    paragraphs: List<String>,
    marks: List<PdfTextMark>,
    selectedPage: Int?,
    onSelectionStart: () -> Unit,
    fontSizeSp: Int,
    onToggleChrome: () -> Unit,
    onSelection: (page: Int, text: String, context: String, place: DocRange?) -> Unit,
    onPreview: (String?) -> Unit,
) {
    val selection = rememberReadingSelection(paragraphs)
    LaunchedEffect(selection) {
        snapshotFlow { selection.active }.collect { if (it) onSelectionStart() }
    }
    LaunchedEffect(selectedPage) {
        if (selectedPage != page) selection.clear()
    }
    val pageMarks = remember(marks, page) { pdfTextMarksFor(marks, page) }
    // Seçim sayfa içinde kalıyor (her sayfanın kendi seçimi); parmak sayfanın
    // sonunu geçince seçim sayfanın son kelimesinde duruyor.
    Column(
        modifier = Modifier.selectionHandles(selection),
        verticalArrangement = Arrangement.spacedBy(MerkezSpacing.md),
    ) {
        paragraphs.indices.forEach { index ->
            HighlightableParagraph(
                index = index,
                selection = selection,
                colors = pageMarks.colors,
                places = pageMarks.places,
                placeColors = pageMarks.placeColors,
                textColor = MaterialTheme.colorScheme.onSurface,
                fontSizeSp = fontSizeSp,
                onZoneTap = { onToggleChrome() },
                onSelection = { text, context -> onSelection(page, text, context, selection.lastPlace) },
                onPreview = onPreview,
            )
        }
    }
}
