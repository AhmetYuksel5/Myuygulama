package com.ahmety.uygulama.feature.vocab

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
    IconButton(
        onClick = onFilter,
        modifier = Modifier.semantics {
            stateDescription = if (filterActive) "Süzgeç açık" else "Süzgeç kapalı"
        },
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
    IconButton(onClick = onToggleView) {
        Icon(
            imageVector = if (listView) MerkezIcons.Cards else MerkezIcons.ListLines,
            contentDescription = if (listView) "Kart görünümü" else "Liste görünümü",
        )
    }
    IconButton(onClick = onAdd) {
        Icon(MerkezIcons.Add, contentDescription = "Kelime ekle")
    }
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { menuOpen = true }) {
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
            // Silme her zaman hata renginde ve en sonda. Liste boşken
            // silinecek bir şey yok; satır soluk kalıyor.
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
