package com.ahmety.uygulama.ui.gestures

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.ahmety.uygulama.feature.gestures.HandleStyles
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ahmety.uygulama.core.designsystem.ChoiceTile
import com.ahmety.uygulama.core.designsystem.ColorSwatchRow
import com.ahmety.uygulama.core.designsystem.InfoSpec
import com.ahmety.uygulama.core.designsystem.MerkezFormat
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezScreen
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.ServiceBanner
import com.ahmety.uygulama.core.designsystem.SettingsNavRow
import com.ahmety.uygulama.core.designsystem.SettingsSliderRow
import com.ahmety.uygulama.core.designsystem.SettingsSwitchRow
import com.ahmety.uygulama.core.designsystem.StatusLine
import com.ahmety.uygulama.core.designsystem.StatusTone
import com.ahmety.uygulama.core.designsystem.Swatch
import com.ahmety.uygulama.core.designsystem.settingsGroup
import com.ahmety.uygulama.core.designsystem.settingsRow
import com.ahmety.uygulama.feature.gestures.CursorMarker
import com.ahmety.uygulama.feature.gestures.CursorMarkerPreview
import com.ahmety.uygulama.feature.gestures.QuickCursorSettings
import kotlin.math.roundToInt

/**
 * İz renklerinin adları; [QuickCursorSettings.IZ_RENKLERI] ile aynı sırada.
 * Renk tek başına işaret olmasın diye her diskin TalkBack'te okunan bir adı
 * var.
 */
private val IZ_RENK_ADLARI = listOf(
    "Kırmızı", "Kehribar", "Yeşil", "Mavi", "Mor", "Turkuaz", "Pembe", "Kirli beyaz",
)

private val GENISLIK_SOZLERI = listOf("Çok dar", "Dar", "Orta", "Geniş", "Çok geniş")
private val KALINLIK_SOZLERI = listOf("Çok ince", "İnce", "Orta", "Kalın", "Çok kalın")

/**
 * Tek elle imleç ayarları.
 *
 * Bu sayfa eskiden kısayolları, sesli yazmayı, uygulama geçişini ve
 * hizmetin tanı kayıtlarını da taşıyordu; kullanıcı imleç ayarını o
 * kalabalığın içinde bulamıyordu. Onlar kendi sayfalarına (ve Sorun
 * giderme'ye) taşındı, burada yalnız imleç ve tutamak kaldı; ilgili
 * sayfalara en alttaki 'İlgili' grubundan gidiliyor.
 */
@Composable
fun QuickCursorScreen(
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    onOpenShortcuts: () -> Unit = {},
    onOpenVoice: () -> Unit = {},
    onOpenAppSwitch: () -> Unit = {},
) {
    val context = LocalContext.current
    val settings = remember { QuickCursorSettings(context) }

    var serviceEnabled by remember { mutableStateOf(QuickCursorSettings.isServiceEnabled(context)) }
    var enabled by remember { mutableStateOf(settings.enabled) }
    var sensitivityTimes10 by remember { mutableIntStateOf((settings.sensitivity * 10).roundToInt()) }
    var izRengi by remember { mutableIntStateOf(settings.izRengi) }
    var marker by remember { mutableIntStateOf(settings.marker) }
    var edgeActions by remember { mutableStateOf(settings.edgeActions) }
    var edgeOnRelease by remember { mutableStateOf(settings.edgeOnRelease) }
    var fixedStart by remember { mutableStateOf(settings.fixedStart) }
    var startHeight by remember { mutableIntStateOf(settings.startHeightPercent) }
    var startX by remember { mutableIntStateOf(settings.startXPercent) }

    // Hizmet sistem ayarlarından açılıp dönülünce durum satırı tazelensin.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                serviceEnabled = QuickCursorSettings.isServiceEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val openService = { context.startActivity(QuickCursorSettings.accessibilitySettingsIntent()) }

    MerkezScreen(title = "Tek elle imleç", onBack = onBack, modifier = modifier) {
        item(key = "service") {
            ToolServiceStatus(name = "Kenar ve imleç", enabled = serviceEnabled, onOpen = openService)
        }

        settingsGroup(key = "cursor", title = "İmleç") {
            SettingsSwitchRow(
                title = "Yüzen butonu göster",
                checked = enabled,
                onCheckedChange = {
                    enabled = it
                    settings.enabled = it
                },
                info = InfoSpec(
                    title = "Tek elle imleç",
                    text = "Ekranın dibindeki tutamağa basıp parmağını gezdirince sanal imleç çıkar; " +
                        "parmağı kaldırınca imlecin durduğu yere dokunulur. Tutamağa uzun basıp " +
                        "sürükleyerek yerini değiştirebilir, iki kez dokunarak kısayol çubuğunu " +
                        "açabilirsin. Dokunuşu gönderebilmek için hizmet jest gönderme yetkisi " +
                        "ister; ekran içeriğini okumaz.",
                ),
            )
            // Tutamak = yüzen buton; görünüm ayarları kendi sayfasında (kullanıcı 2026-12-10).
            SettingsNavRow(
                title = "Yüzen buton ayarları",
                onClick = onOpenShortcuts,
                icon = MerkezIcons.FloatingButton,
            )
        }

        settingsGroup(key = "look", title = "Görünüm") {
            PickerBlock(title = "İmlecin biçimi") {
                MarkerTiles(
                    selected = marker,
                    accent = izRengi,
                    onSelect = {
                        marker = it
                        settings.marker = it
                    },
                )
            }
            PickerBlock(title = "İz rengi") {
                val colors = QuickCursorSettings.IZ_RENKLERI
                ColorSwatchRow(
                    swatches = colors.mapIndexed { i, c ->
                        Swatch(Color(c), IZ_RENK_ADLARI.getOrElse(i) { "Renk ${i + 1}" })
                    },
                    selectedIndex = colors.indexOf(izRengi),
                    onSelect = { i ->
                        izRengi = colors[i]
                        settings.izRengi = colors[i]
                    },
                )
            }
            SettingsSliderRow(
                title = "İmleç hızı",
                value = sensitivityTimes10.toFloat(),
                onValueChange = { sensitivityTimes10 = it.roundToInt() },
                // Saklanan değer eskisi gibi kat (1,0–4,0); kaydırıcı onda birle çalışıyor.
                onValueChangeFinished = { settings.sensitivity = sensitivityTimes10 / 10f },
                valueRange = 10f..40f,
                step = 2f,
                valueLabel = { MerkezFormat.multiplier(it.roundToInt()) },
                startLabel = "Yavaş",
                endLabel = "Hızlı",
            )
        }

        // İmlecin nereden başlayacağı (kullanıcı 2026-12-09).
        settingsGroup(key = "start", title = "Başlangıç yeri") {
            SettingsSwitchRow(
                title = "Sabit yerden başlasın",
                checked = fixedStart,
                onCheckedChange = {
                    fixedStart = it
                    settings.fixedStart = it
                },
            )
            SettingsSliderRow(
                title = "Başlangıç yüksekliği",
                value = startHeight.toFloat(),
                onValueChange = { startHeight = it.roundToInt() },
                onValueChangeFinished = { settings.startHeightPercent = startHeight },
                valueRange = 10f..90f,
                step = 5f,
                valueLabel = { "%${it.roundToInt()}" },
                startLabel = "Üst",
                endLabel = "Alt",
                enabled = fixedStart,
                dependent = true,
            )
            SettingsSliderRow(
                title = "Yatay başlangıç",
                value = startX.toFloat(),
                onValueChange = { startX = it.roundToInt() },
                onValueChangeFinished = { settings.startXPercent = startX },
                valueRange = 5f..95f,
                step = 5f,
                valueLabel = { "%${it.roundToInt()}" },
                startLabel = "Sol",
                endLabel = "Sağ",
                enabled = fixedStart,
                dependent = true,
            )
        }

        settingsGroup(key = "corners", title = "Üst köşeler") {
            SettingsSwitchRow(
                title = "Tepeye götürünce bildirim perdesi açılsın",
                checked = edgeActions,
                onCheckedChange = {
                    edgeActions = it
                    settings.edgeActions = it
                },
                info = InfoSpec(
                    title = "Üst köşeler",
                    text = "İmleci ekranın tepesinden dışarı it: sol yarıda bildirimler, " +
                        "sağ yarıda hızlı ayarlar açılır.",
                ),
            )
            SettingsSwitchRow(
                title = "Parmağı kaldırınca açılsın",
                checked = edgeOnRelease,
                onCheckedChange = {
                    edgeOnRelease = it
                    settings.edgeOnRelease = it
                },
                enabled = edgeActions,
                dependent = true,
            )
        }
    }
}

/**
 * Hizmetin durumu. Kapalıyken kitin kartı; açıkken de sistem sayfasına
 * giden yol kalsın diye satırda 'Ayarları aç' var: eski kartta hizmet
 * açıkken de 'Ayarlar' düğmesi duruyordu, hizmeti kapatmak isteyen oradan
 * gidiyordu.
 */
@Composable
internal fun ToolServiceStatus(
    name: String,
    enabled: Boolean,
    onOpen: () -> Unit,
    restrictedHint: Boolean = false,
) {
    if (enabled) {
        StatusLine(
            text = "$name açık",
            tone = StatusTone.Ok,
            actionLabel = "Ayarları aç",
            onAction = onOpen,
        )
    } else {
        ServiceBanner(name = name, enabled = false, onOpen = onOpen, restrictedHint = restrictedHint)
    }
}

/**
 * Grup içinde başlıklı serbest blok (döşemeler, renk diskleri). Kit
 * satırı olmadığı için grup düzenine [settingsRow] ile tanıtılıyor; yoksa
 * ayırıcı çizgi hizası şaşıyor.
 */
@Composable
private fun PickerBlock(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .settingsRow()
            .fillMaxWidth()
            .padding(horizontal = MerkezSpacing.md, vertical = MerkezSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
    ) {
        Text(title) // Varsayılan yazı stili satır başlığıyla aynı (bodyLarge, Manrope)
        content()
    }
}

/**
 * İmleç biçimi döşemeleri. Önizleme koyu zeminde: imleç açık renkte
 * çiziliyor ve gerçekte de çoğunlukla bir içeriğin üstünde duruyor; açık
 * zeminde biçimler seçilmiyordu. Sabit gri yerine temanın ters yüzeyi,
 * koyu temada da ayırt edilsin diye.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MarkerTiles(selected: Int, accent: Int, onSelect: (Int) -> Unit) {
    val backdrop = MaterialTheme.colorScheme.inverseSurface
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
    ) {
        CursorMarker.NAMES.forEachIndexed { index, name ->
            ChoiceTile(
                label = name,
                selected = index == selected,
                onClick = { onSelect(index) },
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(backdrop),
                ) {
                    AndroidView(
                        factory = { CursorMarkerPreview(it) },
                        update = {
                            it.style = index
                            it.accent = accent
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

/**
 * Yüzen butonun (imlecin tutamağı) açma anahtarı ve görünüm ayarları.
 * Yüzen buton sayfasında duruyor; Tek elle imleç sayfası buraya yönlendiriyor
 * (kullanıcı 2026-12-10).
 */
@Composable
internal fun FloatingButtonControls() {
    val context = LocalContext.current
    val settings = remember { QuickCursorSettings(context) }
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    var shown by remember { mutableStateOf(settings.enabled) }
    var barWidth by remember { mutableIntStateOf(settings.handleWidthDp) }
    var barHeight by remember { mutableIntStateOf(settings.handleHeightDp) }
    var opacity by remember { mutableIntStateOf(settings.opacityPercent) }
    var offset by remember { mutableIntStateOf(settings.bottomOffsetDp) }
    var centerOffset by remember { mutableIntStateOf(settings.centerOffsetDp) }
    SettingsSwitchRow(
        title = "Yüzen butonu göster",
        checked = shown,
        onCheckedChange = {
            shown = it
            settings.enabled = it
        },
    )
    HandleStylePicker(settings)
            SettingsSliderRow(
                title = "Genişlik",
                value = barWidth.toFloat(),
                onValueChange = { barWidth = it.roundToInt() },
                onValueChangeFinished = { settings.handleWidthDp = barWidth },
                valueRange = 60f..320f,
                step = 10f,
                valueLabel = { MerkezFormat.word(it.roundToInt(), 60..320, GENISLIK_SOZLERI) },
                startLabel = "Dar",
                endLabel = "Geniş",
            )
            SettingsSliderRow(
                title = "Kalınlık",
                value = barHeight.toFloat(),
                onValueChange = { barHeight = it.roundToInt() },
                onValueChangeFinished = { settings.handleHeightDp = barHeight },
                valueRange = 8f..56f,
                step = 2f,
                valueLabel = { MerkezFormat.word(it.roundToInt(), 8..56, KALINLIK_SOZLERI) },
                startLabel = "İnce",
                endLabel = "Kalın",
            )
            SettingsSliderRow(
                title = "Alttan uzaklık",
                value = offset.toFloat(),
                onValueChange = { offset = it.roundToInt() },
                onValueChangeFinished = { settings.bottomOffsetDp = offset },
                valueRange = 0f..1200f,
                step = 10f,
                // Ham ölçü yerine ekranın ne kadar yukarısında olduğu: "%12".
                valueLabel = {
                    val v = it.roundToInt()
                    if (v == 0) "Dipte" else MerkezFormat.screenShare(v, screenHeightDp)
                },
                startLabel = "Dipte",
                endLabel = "Yukarıda",
            )
            SettingsSliderRow(
                title = "Yatay yer",
                value = centerOffset.toFloat(),
                onValueChange = { centerOffset = it.roundToInt() },
                onValueChangeFinished = { settings.centerOffsetDp = centerOffset },
                valueRange = -300f..300f,
                step = 10f,
                // Eksi sola, artı sağa kaydırıyor (servis böyle okuyor).
                valueLabel = { MerkezFormat.position(it.roundToInt(), "Solda", "Sağda", limit = 300) },
                startLabel = "Solda",
                endLabel = "Sağda",
            )
            SettingsSliderRow(
                title = "Görünürlük",
                value = opacity.toFloat(),
                onValueChange = { opacity = it.roundToInt() },
                onValueChangeFinished = { settings.opacityPercent = opacity },
                valueRange = 0f..100f,
                step = 1f,
                valueLabel = { MerkezFormat.percent(it.roundToInt()) },
                startLabel = "Görünmez",
                endLabel = "Belirgin",
            )
}

/**
 * Yüzen butonun renk ve desen seçimi (kullanıcı 2026-12-19). Önizlemeler butonun
 * kendi çizim kodunu kullanıyor: ekranda gördüğün, butonun aynısı.
 */
@Composable
private fun HandleStylePicker(settings: QuickCursorSettings) {
    var selected by remember { mutableIntStateOf(settings.handleStyle) }
    androidx.compose.foundation.layout.Column(
        Modifier.settingsRow().padding(vertical = MerkezSpacing.sm),
    ) {
        Text(
            "Renk ve desen",
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(horizontal = MerkezSpacing.md),
        )
        androidx.compose.foundation.lazy.LazyRow(
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = MerkezSpacing.md),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(MerkezSpacing.sm),
            modifier = Modifier.padding(top = MerkezSpacing.xs),
        ) {
            items(HandleStyles.ALL.size) { i ->
                val style = HandleStyles.ALL[i]
                val on = i == selected
                androidx.compose.foundation.layout.Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(MaterialTheme.shapes.medium)
                        .then(
                            if (on) {
                                Modifier.border(2.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.medium)
                            } else {
                                Modifier
                            },
                        )
                        .clickable {
                            selected = i
                            settings.handleStyle = i
                        }
                        .padding(horizontal = MerkezSpacing.xs, vertical = MerkezSpacing.xs),
                ) {
                    androidx.compose.foundation.Canvas(Modifier.size(width = 64.dp, height = 22.dp)) {
                        drawIntoCanvas { c ->
                            val fill = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                            HandleStyles.paint(c.nativeCanvas, 0f, 0f, size.width, size.height, size.height / 2f, style, fill)
                        }
                    }
                    Text(
                        style.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}
