package com.ahmety.uygulama.ui.gestures

import android.content.Context
import com.ahmety.uygulama.core.designsystem.MerkezIconButton
import com.ahmety.uygulama.core.designsystem.SectionHeader
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.core.graphics.drawable.toBitmap
import com.ahmety.uygulama.core.designsystem.AppPickerSheet
import com.ahmety.uygulama.core.designsystem.Choice
import com.ahmety.uygulama.core.designsystem.IconCircle
import com.ahmety.uygulama.core.designsystem.IconTone
import com.ahmety.uygulama.core.designsystem.MerkezActionSheet
import com.ahmety.uygulama.core.designsystem.MerkezChoiceSheet
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezListRow
import com.ahmety.uygulama.core.designsystem.MerkezScreen
import com.ahmety.uygulama.core.designsystem.MerkezSizes
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.PickerApp
import com.ahmety.uygulama.core.designsystem.SheetAction
import com.ahmety.uygulama.core.designsystem.SheetSection
import com.ahmety.uygulama.core.designsystem.rememberMerkezSnackbar
import com.ahmety.uygulama.core.designsystem.settingsGroup
import kotlin.math.roundToInt
import com.ahmety.uygulama.core.designsystem.MerkezFormat
import com.ahmety.uygulama.core.designsystem.SettingsActionRow
import com.ahmety.uygulama.core.designsystem.SettingsSliderRow
import com.ahmety.uygulama.core.designsystem.settingsRow
import androidx.compose.ui.res.vectorResource
import com.ahmety.uygulama.feature.gestures.Features
import com.ahmety.uygulama.feature.gestures.Shortcut
import com.ahmety.uygulama.feature.gestures.ShortcutKind
import com.ahmety.uygulama.feature.gestures.ShortcutStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Kısayol çubuğunun içeriği.
 *
 * Eskiden Tek elle imleç sayfasının ortasında bir bölümdü; uzun sayfada
 * kayboluyordu ve çubuğun nasıl açıldığı yalnız uzun basınca okunuyordu.
 * Artık kendi sayfası var.
 * Sıra ve içerik eskisi gibi [ShortcutStore]'da; panel aynı listeyi okur.
 */
@Composable
fun ShortcutsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    /** Paneldeki + ile gelindi: ekleme seçenekleri hemen açılsın. */
    startAdding: Boolean = false,
) {
    val context = LocalContext.current
    val snackbar = rememberMerkezSnackbar()
    val store = remember { ShortcutStore(context) }
    var list by remember { mutableStateOf(store.items) }
    var iconSize by remember { androidx.compose.runtime.mutableIntStateOf(store.iconSizeDp) }
    var iconGap by remember { androidx.compose.runtime.mutableIntStateOf(store.iconGapDp) }
    var adding by remember { mutableStateOf(startAdding) }
    var pickingApp by remember { mutableStateOf(false) }
    var pickingSystem by remember { mutableStateOf(false) }
    var pickingToggle by remember { mutableStateOf(false) }
    // Rehberden gelen kişi; aramak mı WhatsApp mı diye sorulacak.
    var contact by remember { mutableStateOf<Pair<String, String>?>(null) }

    val contactPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val uri = result.data?.data
        if (uri != null) contact = readContact(context, uri)
    }

    fun add(item: Shortcut) {
        store.add(item)
        list = store.items
    }

    fun move(from: Int, to: Int) {
        store.move(from, to)
        list = store.items
    }

    // Kaldırma hemen uygulanır, yanlışlıkla olduysa snackbar'dan aynı yere
    // geri konur: onay penceresi her seferinde sormaktan daha az yorucu.
    fun remove(index: Int) {
        val removed = list.getOrNull(index) ?: return
        // Kısayolun paneldeki yeri de siliniyor; geri alınınca aynı yere dönsün.
        val spot = store.positions()[removed.id]
        store.removeAt(index)
        list = store.items
        snackbar.showUndo(
            message = "Kısayol kaldırıldı",
            onUndo = {
                val now = store.items.toMutableList()
                now.add(index.coerceAtMost(now.size), removed)
                store.items = now
                if (spot != null) store.setPosition(removed, spot)
                list = store.items
            },
        )
    }

    MerkezScreen(
        title = "Yüzen buton",
        onBack = onBack,
        modifier = modifier,
    ) {
        // Yüzen butonun kendi aç/kapa ve görünüm ayarları (kullanıcı 2026-12-10).
        settingsGroup(key = "button", title = "Görünüm") {
            FloatingButtonControls()
        }
        // Panelde kısayolların üstünde: takvim barı ve widget'lar (kullanıcı 2026-12-22).
        settingsGroup(key = "panel_ek", title = "Panelde") {
            PanelExtrasRows()
        }
        // Panelde kısayollar elle taşınıyor (basılı tut, sürükle); burada
        // yalnız boyut ve yerleri baştan dizme (kullanıcı 2026-12-13).
        settingsGroup(key = "panel", title = "Kısayollar") {
            SettingsSliderRow(
                title = "Simge boyutu",
                value = iconSize.toFloat(),
                onValueChange = { iconSize = it.roundToInt() },
                onValueChangeFinished = { store.iconSizeDp = iconSize },
                valueRange = ShortcutStore.ICON_MIN.toFloat()..ShortcutStore.ICON_MAX.toFloat(),
                step = 2f,
                valueLabel = { MerkezFormat.word(it.roundToInt(), ShortcutStore.ICON_MIN..ShortcutStore.ICON_MAX, SIMGE_SOZLERI) },
                startLabel = "Küçük",
                endLabel = "Büyük",
            )
            SettingsSliderRow(
                title = "Simge aralığı",
                value = iconGap.toFloat(),
                onValueChange = { iconGap = it.roundToInt() },
                onValueChangeFinished = { store.iconGapDp = iconGap },
                valueRange = ShortcutStore.GAP_MIN.toFloat()..ShortcutStore.GAP_MAX.toFloat(),
                step = 1f,
                valueLabel = { MerkezFormat.word(it.roundToInt(), ShortcutStore.GAP_MIN..ShortcutStore.GAP_MAX, ARALIK_SOZLERI) },
                startLabel = "Sık",
                endLabel = "Geniş",
            )
            SettingsActionRow(
                title = "Yerleri sıfırla",
                icon = MerkezIcons.Refresh,
                onClick = {
                    val before = store.positions()
                    store.clearPositions()
                    snackbar.showUndo(
                        message = "Yerler sıfırlandı",
                        onUndo = {
                            store.items.forEach { item -> before[item.id]?.let { store.setPosition(item, it) } }
                        },
                    )
                },
            )
        }
        if (list.isEmpty()) {
            settingsGroup(key = "list") {
                SettingsActionRow(title = "Kısayol ekle", icon = MerkezIcons.Add, onClick = { adding = true })
            }
        } else {
            // Ekleme listenin başlığında sabit bir +: yüzen düğme listenin üstünü
            // kapatıyordu (kullanıcı 2026-12-19: "artı şeklinde sabit dursun").
            item(key = "list_header") {
                SectionHeader(
                    text = "Eklenenler",
                    action = {
                        MerkezIconButton(onClick = { adding = true }, tip = "Kısayol ekle") {
                            Icon(MerkezIcons.Add, contentDescription = "Kısayol ekle")
                        }
                    },
                )
            }
            settingsGroup(key = "list") {
                list.forEachIndexed { index, item ->
                    ShortcutRow(
                        item = item,
                        canMoveUp = index > 0,
                        canMoveDown = index < list.lastIndex,
                        onMoveUp = { move(index, index - 1) },
                        onMoveDown = { move(index, index + 1) },
                        onRemove = { remove(index) },
                    )
                }
            }
        }
    }

    if (adding) {
        MerkezActionSheet(
            onDismiss = { adding = false },
            title = "Ne eklensin?",
            sections = listOf(
                SheetSection(
                    actions = listOf(
                        SheetAction("Uygulama", MerkezIcons.Apps, onClick = { pickingApp = true }),
                        SheetAction(
                            "Kişi",
                            MerkezIcons.Phone,
                            onClick = {
                                // Sistemin kendi seçicisi: rehber izni istemeden yalnız
                                // seçilen kişinin numarası okunabiliyor.
                                contactPicker.launch(
                                    Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI),
                                )
                            },
                        ),
                        SheetAction(
                            "Telefon işlevi",
                            MerkezIcons.Settings,
                            onClick = { pickingSystem = true },
                        ),
                        SheetAction(
                            "Aç/kapa düğmesi",
                            MerkezIcons.Shield,
                            onClick = { pickingToggle = true },
                        ),
                    ),
                ),
            ),
        )
    }

    if (pickingApp) {
        val apps by produceState<List<PickerApp>?>(null) { value = loadPickerApps(context) }
        AppPickerSheet(
            title = "Uygulama seç",
            apps = apps,
            onDismiss = { pickingApp = false },
            onPick = { app -> add(Shortcut(ShortcutKind.APP, app.id, app.label)) },
        )
    }

    if (pickingSystem) {
        MerkezChoiceSheet(
            title = "Telefon işlevi",
            choices = ShortcutStore.SYSTEM.map { (key, label) ->
                Choice(value = key, label = label, icon = systemIcon(key))
            },
            selected = null,
            onSelect = { key ->
                add(Shortcut(ShortcutKind.SYSTEM, key, ShortcutStore.SYSTEM[key] ?: key))
            },
            onDismiss = { pickingSystem = false },
        )
    }

    if (pickingToggle) {
        // Panelde zaten duran ikinci kez eklenmesin.
        val there = list.filter { it.kind == ShortcutKind.TOGGLE }.map { it.value }.toSet()
        MerkezChoiceSheet(
            title = "Aç/kapa düğmesi",
            choices = Features.forPanel.filter { it.name !in there }.map { f ->
                Choice(value = f, label = f.label, icon = ImageVector.vectorResource(f.icon))
            },
            selected = null,
            onSelect = { f -> add(Shortcut(ShortcutKind.TOGGLE, f.name, f.short)) },
            onDismiss = { pickingToggle = false },
        )
    }

    contact?.let { (name, number) ->
        MerkezActionSheet(
            onDismiss = { contact = null },
            title = name,
            subtitle = number,
            sections = listOf(
                SheetSection(
                    actions = listOf(
                        SheetAction("Ara", MerkezIcons.Phone, onClick = {
                            add(Shortcut(ShortcutKind.CALL, number, name))
                        }),
                        SheetAction("WhatsApp'tan yaz", MerkezIcons.Chat, onClick = {
                            add(Shortcut(ShortcutKind.WHATSAPP, number, name))
                        }),
                    ),
                ),
            ),
        )
    }
}

/**
 * Tek kısayol satırı. Sıra ve kaldırma ⋮ menüsünde: üç eylem satıra
 * düğme olarak dizilince başlık sıkışıyordu. Uçta 'Yukarı/Aşağı taşı'
 * gizlenmiyor, soluk duruyor; menü her satırda aynı yerde aynı sırada.
 */
@Composable
private fun ShortcutRow(
    item: Shortcut,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    MerkezListRow(
        // Tek satır, alt yazısız ve sık (kullanıcı 2026-12-19: "çok yer kaplıyor, altında
        // 'Uygulama' yazmasına gerek yok"); türü zaten simgeden belli.
        headline = if (item.kind == ShortcutKind.TOGGLE) Features.of(item.value)?.label ?: item.label else item.label,
        headlineMaxLines = 1,
        modifier = Modifier.settingsRow(hasIcon = true),
        contentPadding = PaddingValues(start = MerkezSpacing.md, end = MerkezSpacing.xxs, top = 0.dp, bottom = 0.dp),
        leading = { ShortcutIcon(item) },
        trailing = {
            Box {
                MerkezIconButton(onClick = { menu = true }, tip = "${item.label} için seçenekler") {
                    Icon(MerkezIcons.MoreVert, contentDescription = "${item.label} için seçenekler")
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("Yukarı taşı") },
                        leadingIcon = { Icon(MerkezIcons.ArrowUp, contentDescription = null) },
                        enabled = canMoveUp,
                        onClick = {
                            menu = false
                            onMoveUp()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Aşağı taşı") },
                        leadingIcon = { Icon(MerkezIcons.ArrowDown, contentDescription = null) },
                        enabled = canMoveDown,
                        onClick = {
                            menu = false
                            onMoveDown()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Kaldır", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = {
                            Icon(MerkezIcons.Trash, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        },
                        onClick = {
                            menu = false
                            onRemove()
                        },
                    )
                }
            }
        },
    )
}

/** Uygulamada kendi ikonu; kişi ve telefon işlevinde anlamını taşıyan simge. */
@Composable
private fun ShortcutIcon(item: Shortcut) {
    when (item.kind) {
        ShortcutKind.APP -> {
            val icon = rememberPackageIcon(item.value)
            if (icon != null) {
                Image(
                    bitmap = icon,
                    contentDescription = null,
                    modifier = Modifier
                        .size(MerkezSizes.iconCircle)
                        .clip(MaterialTheme.shapes.small),
                )
            } else {
                IconCircle(MerkezIcons.Apps)
            }
        }
        ShortcutKind.CALL -> IconCircle(MerkezIcons.Phone, tone = IconTone.Phone)
        ShortcutKind.WHATSAPP -> IconCircle(MerkezIcons.Chat, tone = IconTone.Success)
        ShortcutKind.SYSTEM -> IconCircle(systemIcon(item.value))
        ShortcutKind.TOGGLE -> IconCircle(Features.of(item.value)?.let { ImageVector.vectorResource(it.icon) } ?: MerkezIcons.Apps)
    }
}

/**
 * Uygulama ikonu; paket kaldırıldıysa null. Çözme IO'da: listede birkaç
 * ikon ana iş parçacığında çözülünce sayfa açılırken takılıyordu.
 */
@Composable
private fun rememberPackageIcon(pkg: String): ImageBitmap? {
    val context = LocalContext.current
    val sizePx = with(LocalDensity.current) { MerkezSizes.iconCircle.roundToPx() }.coerceAtLeast(1)
    val icon by produceState<ImageBitmap?>(null, pkg) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                context.packageManager.getApplicationIcon(pkg).toBitmap(sizePx, sizePx).asImageBitmap()
            }.getOrNull()
        }
    }
    return icon
}

private fun systemIcon(key: String): ImageVector = when (key) {
    "last_app" -> MerkezIcons.Swap
    "ask_screen" -> MerkezIcons.Sparkle
    "screen_agent" -> MerkezIcons.Agent
    "clipboard" -> MerkezIcons.Clipboard
    "notifications" -> MerkezIcons.Bell
    "quick_settings" -> MerkezIcons.Settings
    "recents", "system_recents" -> MerkezIcons.Recents
    "home" -> MerkezIcons.Home
    "back" -> MerkezIcons.Back
    "screenshot" -> MerkezIcons.Image
    "lock" -> MerkezIcons.Lock
    "power" -> PowerIcon
    else -> MerkezIcons.Apps
}

/**
 * Seçilen kişinin adı ve numarası.
 *
 * Okuma izni yok; seçici yalnız seçilen satırı okumaya geçici izin
 * veriyor, o yüzden sorgu tam o adrese yapılıyor.
 */
private fun readContact(context: Context, uri: Uri): Pair<String, String>? = runCatching {
    context.contentResolver.query(
        uri,
        arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
        ),
        null,
        null,
        null,
    )?.use { cursor ->
        if (!cursor.moveToFirst()) return@use null
        val name = cursor.getString(0).orEmpty()
        val number = cursor.getString(1).orEmpty()
        if (number.isBlank()) null else name.ifBlank { number } to number
    }
}.getOrNull()

internal val SIMGE_SOZLERI = listOf("Çok küçük", "Küçük", "Orta", "Büyük", "Çok büyük")
private val ARALIK_SOZLERI = listOf("Bitişik", "Sık", "Orta", "Geniş", "Çok geniş")
