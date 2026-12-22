package com.ahmety.uygulama.feature.vocab

import androidx.compose.foundation.background
import com.ahmety.uygulama.core.designsystem.MerkezIconButton
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.ahmety.uygulama.core.designsystem.merkezColors
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.ahmety.uygulama.core.designsystem.MerkezFilterChips
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezSizes
import com.ahmety.uygulama.core.designsystem.MerkezSpacing

/**
 * Başlığın sağındaki düğmeler: Süzgeç, Kart/Liste, Ekle ve ⋮.
 *
 * Eskiden burada dört metin düğmesi ve bir kalem simgesi vardı; dar
 * ekranda başlığı kırpıyorlardı ve 'Ayar'ın ne ayarı olduğu belli
 * değildi. Sık kullanılanlar simge, seyrek olanlar ⋮ içinde.
 */
@Composable
internal fun RowScope.VocabActions(
    filterActive: Boolean,
    listView: Boolean,
    canPurge: Boolean,
    onFilter: () -> Unit,
    onToggleView: () -> Unit,
    onAdd: () -> Unit,
    onSettings: () -> Unit,
    onPurge: () -> Unit,
) {
    MerkezIconButton(
        onClick = onFilter,
        modifier = Modifier.semantics {
            stateDescription = if (filterActive) "Süzgeç açık" else "Süzgeç kapalı"
        },
        tip = "Süzgeç",
    ) {
        Box {
            Icon(MerkezIcons.Filter, contentDescription = "Süzgeç")
            // Süzgeç bir şey saklıyorsa simgenin köşesinde nokta: boş
            // görünen destenin sebebi bir bakışta anlaşılsın.
            if (filterActive) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = MerkezSpacing.xxs / 2, y = -MerkezSpacing.xxs / 2)
                        .size(MerkezSpacing.xs)
                        .background(MaterialTheme.colorScheme.primary, CircleShape),
                )
            }
        }
    }
    MerkezIconButton(onClick = onToggleView, tip = if (listView) "Kart görünümü" else "Liste görünümü") {
        Icon(
            imageVector = if (listView) MerkezIcons.Cards else MerkezIcons.ListLines,
            contentDescription = if (listView) "Kart görünümü" else "Liste görünümü",
        )
    }
    MerkezIconButton(onClick = onAdd, tip = "Kelime ekle") {
        Icon(MerkezIcons.Add, contentDescription = "Kelime ekle")
    }
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        MerkezIconButton(onClick = { menuOpen = true }, tip = "Diğer seçenekler") {
            Icon(MerkezIcons.MoreVert, contentDescription = "Diğer seçenekler")
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text("Kelime ayarları") },
                leadingIcon = { Icon(MerkezIcons.Settings, null, Modifier.size(MerkezSizes.iconSmall)) },
                onClick = {
                    menuOpen = false
                    onSettings()
                },
            )
            // Silme her zaman hata renginde ve en sonda. Yalnız listede:
            // kart destesinde neyin silineceği ekranda görünmüyor. Liste
            // boşken silinecek bir şey yok; satır soluk kalıyor.
            if (listView) {
                DropdownMenuItem(
                    text = { Text("Listedekileri sil…", color = MaterialTheme.colorScheme.error) },
                    leadingIcon = {
                        Icon(
                            MerkezIcons.Trash,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(MerkezSizes.iconSmall),
                        )
                    },
                    enabled = canPurge,
                    onClick = {
                        menuOpen = false
                        onPurge()
                    },
                )
            }
        }
    }
}

/**
 * Kip çipleri. Sıra günlük işten başlıyor: önce Tekrar ve Yeni, sonra
 * gözden geçirme bölmeleri. Sayı yalnız ilk ikisinde; ötekilerde sayı bir
 * yapılacak iş söylemiyor, yalnız kalabalık ediyordu.
 */
@Composable
internal fun ModeChips(
    state: VocabUiState,
    onMode: (VocabMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    MerkezFilterChips(
        options = MODE_ORDER,
        selected = setOf(state.mode),
        onToggle = onMode,
        label = { it.label },
        count = { mode ->
            when (mode) {
                VocabMode.TODAY -> state.dueToday
                VocabMode.NEW -> state.newCount
                else -> null
            }
        },
        wrap = false,
        modifier = modifier,
    )
}

private val MODE_ORDER = listOf(
    VocabMode.TODAY,
    VocabMode.NEW,
    VocabMode.ALL,
    VocabMode.KNOWN,
    VocabMode.IGNORED,
)

/**
 * Mavi (kelime) ve kırmızı (ifade) kalem seçimi. Dolu nokta destede var
 * demek; ikisi de dolu "hepsi". Tek dolu kalana dokununca ikisi birden
 * açılıyor: boşaltılsa deste boş kalırdı, hiçbir şey olmasa düğme bozuk sanılıyordu.
 */
@Composable
internal fun PenDots(pen: VocabPen, onPen: (VocabPen) -> Unit) {
    val blueOn = pen != VocabPen.RED
    val redOn = pen != VocabPen.BLUE
    val colors = MaterialTheme.merkezColors
    Row {
        PenDot(color = colors.penWord, on = blueOn, label = "Kelimeler") {
            when (pen) {
                VocabPen.BOTH -> onPen(VocabPen.RED)
                VocabPen.RED -> onPen(VocabPen.BOTH)
                VocabPen.BLUE -> onPen(VocabPen.BOTH)
            }
        }
        PenDot(color = colors.penPhrase, on = redOn, label = "İfadeler") {
            when (pen) {
                VocabPen.BOTH -> onPen(VocabPen.BLUE)
                VocabPen.BLUE -> onPen(VocabPen.BOTH)
                VocabPen.RED -> onPen(VocabPen.BOTH)
            }
        }
    }
}

@Composable
private fun PenDot(color: Color, on: Boolean, label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(MerkezSizes.touch)
            .clip(CircleShape)
            .toggleable(value = on, role = Role.Checkbox, onValueChange = { onClick() })
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(PEN_DOT)
                .then(
                    if (on) {
                        Modifier.background(color, CircleShape)
                    } else {
                        Modifier.border(2.dp, color, CircleShape)
                    },
                ),
        )
    }
}

private val PEN_DOT = 16.dp
