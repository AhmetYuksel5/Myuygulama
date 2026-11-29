package com.ahmety.uygulama.ui.gestures

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ahmety.uygulama.core.designsystem.AppPickerSheet
import com.ahmety.uygulama.core.designsystem.Choice
import com.ahmety.uygulama.core.designsystem.InfoSpec
import com.ahmety.uygulama.core.designsystem.MerkezFormat
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezScreen
import com.ahmety.uygulama.core.designsystem.MerkezSizes
import com.ahmety.uygulama.core.designsystem.MerkezSpacing
import com.ahmety.uygulama.core.designsystem.PickerApp
import com.ahmety.uygulama.core.designsystem.ServiceBanner
import com.ahmety.uygulama.core.designsystem.SettingsChoiceRow
import com.ahmety.uygulama.core.designsystem.SettingsMultiChoiceRow
import com.ahmety.uygulama.core.designsystem.SettingsNavRow
import com.ahmety.uygulama.core.designsystem.SettingsSegmentedRow
import com.ahmety.uygulama.core.designsystem.SettingsSliderRow
import com.ahmety.uygulama.core.designsystem.SettingsSwitchRow
import com.ahmety.uygulama.core.designsystem.StatusLine
import com.ahmety.uygulama.core.designsystem.StatusTone
import com.ahmety.uygulama.core.designsystem.settingsGroup
import com.ahmety.uygulama.feature.gestures.GestureAction
import com.ahmety.uygulama.feature.gestures.GestureFeedback
import com.ahmety.uygulama.feature.gestures.GestureSettings
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Yön ayrımı açısının saklanan sınırları ([GestureSettings.backAngleDegrees] ile aynı). */
private const val ANGLE_MIN = 15
private const val ANGLE_MAX = 75

// Kenar seçimi tek bir küme olarak gösteriliyor; ayarda iki ayrı anahtar.
private enum class Edge(val label: String) { LEFT("Sol"), RIGHT("Sağ") }

@Composable
fun GestureSettingsScreen(
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    onOpenAppSwitch: () -> Unit = {},
) {
    val context = LocalContext.current
    val settings = remember { GestureSettings(context) }

    var serviceEnabled by remember { mutableStateOf(GestureSettings.isServiceEnabled(context)) }
    var enabled by remember { mutableStateOf(settings.enabled) }
    var showLeft by remember { mutableStateOf(settings.showLeft) }
    var showRight by remember { mutableStateOf(settings.showRight) }
    var widthDp by remember { mutableIntStateOf(settings.widthDp) }
    var heightDp by remember { mutableIntStateOf(settings.heightDp) }
    var offsetDp by remember { mutableIntStateOf(settings.verticalOffsetDp) }
    var opacity by remember { mutableIntStateOf(settings.opacityPercent) }
    var vibrate by remember { mutableStateOf(settings.vibrateEnabled) }
    var sound by remember { mutableStateOf(settings.soundEnabled) }
    var soundVolume by remember { mutableIntStateOf(settings.soundVolume) }
    var vibrateStrength by remember { mutableIntStateOf(settings.vibrateStrength) }
    var backAngle by remember { mutableIntStateOf(settings.backAngleDegrees) }
    var up by remember { mutableStateOf(settings.swipeUpAction) }
    var down by remember { mutableStateOf(settings.swipeDownAction) }
    var inward by remember { mutableStateOf(settings.swipeInAction) }
    var longPress by remember { mutableStateOf(settings.longPressAction) }
    var longPressMs by remember { mutableIntStateOf(settings.longPressMs) }
    var doubleTap by remember { mutableStateOf(settings.doubleTapAction) }

    // Her jest kendi uygulamasını taşıyor; seçici hangi jest için açıldıysa onun anahtarı.
    var pickingFor by rememberSaveable { mutableStateOf<String?>(null) }
    // Seçilen uygulamanın adı satırda görünsün diye sürüm sayacı: paket adı
    // değişince etiket yeniden okunuyor.
    var appRevision by remember { mutableIntStateOf(0) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                serviceEnabled = GestureSettings.isServiceEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val openAccessibility = { context.startActivity(GestureSettings.accessibilitySettingsIntent()) }

    // Bir jestin satırda görünen değeri: "Uygulama aç" ise hangi uygulama olduğu da.
    fun actionValue(action: GestureAction, gestureKey: String): String? {
        if (action != GestureAction.OPEN_APP) return null
        val pkg = settings.appFor(gestureKey)
        val label = if (pkg.isBlank()) {
            null
        } else {
            runCatching {
                val pm = context.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            }.getOrNull()
        }
        return if (label == null) "Uygulama aç: seçilmedi" else "Uygulama aç: $label"
    }

    // "Uygulama aç" seçilince eylem hemen kaydedilir (eskisi gibi) ve hangi
    // uygulama olduğunu sormak için seçici açılır; yeniden seçilirse uygulama
    // değiştirilebilir.
    fun choose(action: GestureAction, gestureKey: String, apply: (GestureAction) -> Unit) {
        apply(action)
        if (action == GestureAction.OPEN_APP) pickingFor = gestureKey
    }

    val choices = remember { gestureChoices() }

    MerkezScreen(title = "Kenar hareketleri", onBack = onBack, modifier = modifier) {
        item(key = "service") {
            if (serviceEnabled) {
                // Açıkken de sistem sayfasına giden yol kalsın (eski kartta 'Ayarlar' vardı).
                StatusLine(
                    text = "Kenar ve imleç açık",
                    tone = StatusTone.Ok,
                    actionLabel = "Ayarları aç",
                    onAction = openAccessibility,
                )
            } else {
                ServiceBanner(
                    name = "Kenar ve imleç",
                    enabled = false,
                    onOpen = openAccessibility,
                    consequence = "Kenar hareketleri çalışmaz",
                    restrictedHint = true,
                )
            }
        }

        settingsGroup(
            key = "strip",
            title = "Şerit",
            info = InfoSpec(
                title = "Kenar şeridi",
                text = "İki kenarı birden açabilirsin. Şeridin kapladığı yerde sistemin kenardan " +
                    "geri hareketi çalışmaz; çakışma olursa şeridi kısalt ya da kaydır.\n\n" +
                    "Son uygulamalar ve bildirimler gibi komutları vermenin tek yolu Kenar ve imleç " +
                    "hizmeti. Bu hizmet ekranın içeriğini okumaz: şifreni ya da bakiyeni göremez, " +
                    "yalnız parmak hareketini alır.",
            ),
        ) {
            SettingsSwitchRow(
                title = "Şeridi göster",
                checked = enabled,
                onCheckedChange = {
                    enabled = it
                    settings.enabled = it
                },
                summary = if (enabled) "Kenardaki şerit hareketleri alır" else "Kenar hareketleri kapalı",
            )
            SettingsMultiChoiceRow(
                title = "Hangi kenar",
                options = Edge.entries.toList(),
                selected = buildSet {
                    if (showLeft) add(Edge.LEFT)
                    if (showRight) add(Edge.RIGHT)
                },
                onToggle = { edge ->
                    when (edge) {
                        Edge.LEFT -> {
                            showLeft = !showLeft
                            settings.showLeft = showLeft
                        }
                        Edge.RIGHT -> {
                            showRight = !showRight
                            settings.showRight = showRight
                        }
                    }
                },
                label = { it.label },
                minSelected = 1,
                enabled = enabled,
            )
            // Şerit kaydırıcıları her adımda kaydediyor: hizmet ayarları
            // dinleyip şeridi anında yeniden çiziyor, canlı önizleme bu.
            SettingsSliderRow(
                title = "Şerit genişliği",
                value = widthDp.toFloat(),
                onValueChange = { v ->
                    val n = v.roundToInt()
                    if (n != widthDp) {
                        widthDp = n
                        settings.widthDp = n
                    }
                },
                valueRange = 2f..16f,
                step = 1f,
                valueLabel = { MerkezFormat.word(it.roundToInt(), 2..16, listOf("Çok ince", "İnce", "Orta", "Kalın", "Çok kalın")) },
                startLabel = "İnce",
                endLabel = "Kalın",
                enabled = enabled,
            )
            SettingsSliderRow(
                title = "Şerit boyu",
                value = heightDp.toFloat(),
                onValueChange = { v ->
                    val n = v.roundToInt()
                    if (n != heightDp) {
                        heightDp = n
                        settings.heightDp = n
                    }
                },
                valueRange = 60f..500f,
                step = 20f,
                valueLabel = { MerkezFormat.screenShare(it.roundToInt(), screenHeightDp) },
                startLabel = "Kısa",
                endLabel = "Uzun",
                summary = "Ekran yüksekliğinin payı",
                info = InfoSpec(
                    title = "Şerit boyu",
                    text = "Şerit çok uzunsa sistemin geri hareketiyle çakışabilir.",
                ),
                enabled = enabled,
            )
            // Saklanan değer merkeze göre kayma: eksi yukarı, artı aşağı
            // (hizmet onu pencerenin y'sine CENTER_VERTICAL ile veriyor).
            // Kaydırıcı ters çevrildi ki sağa çekmek şeridi yukarı taşısın.
            SettingsSliderRow(
                title = "Şeridin yeri",
                value = (-offsetDp).toFloat(),
                onValueChange = { v ->
                    val n = -v.roundToInt()
                    if (n != offsetDp) {
                        offsetDp = n
                        settings.verticalOffsetDp = n
                    }
                },
                valueRange = -300f..300f,
                step = 20f,
                valueLabel = { MerkezFormat.position(it.roundToInt(), negative = "Aşağıda", positive = "Yukarıda") },
                startLabel = "Aşağıda",
                endLabel = "Yukarıda",
                enabled = enabled,
            )
            SettingsSliderRow(
                title = "Görünürlük",
                value = opacity.toFloat(),
                onValueChange = { v ->
                    val n = v.roundToInt()
                    if (n != opacity) {
                        opacity = n
                        settings.opacityPercent = n
                    }
                },
                valueRange = 0f..100f,
                step = 1f,
                valueLabel = { MerkezFormat.percent(it.roundToInt()) },
                startLabel = "Görünmez",
                endLabel = "Belirgin",
                summary = "Görünmezken de dokunuşu algılar",
                info = InfoSpec(
                    title = "Görünürlük",
                    text = "En düşükte şerit görünmez olur ama dokunuşu yine alır. Kilit ekranında şerit çizilmez.",
                ),
                enabled = enabled,
            )
        }

        settingsGroup(key = "gestures", title = "Hareketler") {
            SettingsChoiceRow(
                title = "Yukarı kaydırınca",
                choices = choices,
                selected = up,
                onSelect = { a -> choose(a, GestureSettings.GESTURE_UP) { up = it; settings.swipeUpAction = it } },
                valueOverride = remember(up, appRevision) { actionValue(up, GestureSettings.GESTURE_UP) },
                enabled = enabled,
            )
            SettingsChoiceRow(
                title = "Aşağı kaydırınca",
                choices = choices,
                selected = down,
                onSelect = { a -> choose(a, GestureSettings.GESTURE_DOWN) { down = it; settings.swipeDownAction = it } },
                valueOverride = remember(down, appRevision) { actionValue(down, GestureSettings.GESTURE_DOWN) },
                enabled = enabled,
            )
            SettingsChoiceRow(
                title = "İçeri kaydırınca",
                choices = choices,
                selected = inward,
                onSelect = { a -> choose(a, GestureSettings.GESTURE_IN) { inward = it; settings.swipeInAction = it } },
                valueOverride = remember(inward, appRevision) { actionValue(inward, GestureSettings.GESTURE_IN) },
                enabled = enabled,
            )
            SettingsChoiceRow(
                title = "Uzun basınca",
                choices = choices,
                selected = longPress,
                onSelect = { a -> choose(a, GestureSettings.GESTURE_LONG) { longPress = it; settings.longPressAction = it } },
                valueOverride = remember(longPress, appRevision) { actionValue(longPress, GestureSettings.GESTURE_LONG) },
                enabled = enabled,
            )
            SettingsSliderRow(
                title = "Basılı tutma süresi",
                value = longPressMs.toFloat(),
                onValueChange = { v ->
                    val n = v.roundToInt()
                    if (n != longPressMs) {
                        longPressMs = n
                        settings.longPressMs = n
                    }
                },
                valueRange = 100f..800f,
                step = 10f,
                valueLabel = { MerkezFormat.seconds(it.roundToInt()) },
                startLabel = "Kısa",
                endLabel = "Uzun",
                enabled = enabled && longPress != GestureAction.NONE,
                dependent = true,
            )
            SettingsChoiceRow(
                title = "Çift dokununca",
                choices = choices,
                selected = doubleTap,
                onSelect = { a -> choose(a, GestureSettings.GESTURE_DOUBLE) { doubleTap = it; settings.doubleTapAction = it } },
                valueOverride = remember(doubleTap, appRevision) { actionValue(doubleTap, GestureSettings.GESTURE_DOUBLE) },
                enabled = enabled,
            )
            SettingsSliderRow(
                title = "Yön ayrımı",
                value = backAngle.toFloat(),
                onValueChange = { v ->
                    val n = v.roundToInt().coerceIn(ANGLE_MIN, ANGLE_MAX)
                    if (n != backAngle) {
                        backAngle = n
                        settings.backAngleDegrees = n
                    }
                },
                valueRange = ANGLE_MIN.toFloat()..ANGLE_MAX.toFloat(),
                step = 1f,
                valueLabel = { MerkezFormat.degrees(it.roundToInt()) },
                startLabel = "Dikey baskın",
                endLabel = "İçeri baskın",
                info = InfoSpec(
                    title = "Yön ayrımı",
                    text = "Parmağın yatayla yaptığı açı bu çizginin altındaysa hareket içeri (geri) " +
                        "sayılır, üstündeyse yukarı ya da aşağı. Çizimdeki kolu sürükleyerek ya da " +
                        "dokunarak da ayarlayabilirsin.",
                ),
                enabled = enabled,
                preview = {
                    AnglePreview(
                        angle = backAngle,
                        enabled = enabled,
                        onAngleChange = {
                            backAngle = it
                            settings.backAngleDegrees = it
                        },
                    )
                },
            )
        }

        settingsGroup(key = "feedback", title = "Geri bildirim") {
            SettingsSwitchRow(
                title = "Titreşim",
                checked = vibrate,
                onCheckedChange = {
                    vibrate = it
                    settings.vibrateEnabled = it
                    if (it) GestureFeedback.vibrate(context, settings)
                },
                enabled = enabled,
            )
            SettingsSegmentedRow(
                title = "Titreşim gücü",
                options = listOf(0, 1, 2),
                selected = vibrateStrength,
                onSelect = {
                    vibrateStrength = it
                    settings.vibrateStrength = it
                    // Farkı hissettirmek için hemen titreştir.
                    GestureFeedback.vibrate(context, settings)
                },
                label = { listOf("Hafif", "Orta", "Güçlü")[it] },
                enabled = enabled && vibrate,
                dependent = true,
            )
            SettingsSwitchRow(
                title = "Bip sesi",
                checked = sound,
                onCheckedChange = {
                    sound = it
                    settings.soundEnabled = it
                    if (it) GestureFeedback.beep(settings)
                },
                info = InfoSpec(
                    title = "Bip sesi",
                    text = "Hareket algılanınca kısa bir bip çalar. Düzeyi telefonun ses ayarından bağımsızdır.",
                ),
                enabled = enabled,
            )
            SettingsSliderRow(
                title = "Bip sesi düzeyi",
                value = soundVolume.toFloat(),
                onValueChange = { v ->
                    val n = v.roundToInt()
                    if (n != soundVolume) {
                        soundVolume = n
                        settings.soundVolume = n
                    }
                },
                // Sürüklerken her adımda çalarsa bip yığılıyor; bırakınca bir kez duyulsun.
                onValueChangeFinished = { GestureFeedback.beep(settings) },
                valueRange = 5f..100f,
                step = 5f,
                valueLabel = { MerkezFormat.percent(it.roundToInt()) },
                startLabel = "Kısık",
                endLabel = "Yüksek",
                enabled = enabled && sound,
                dependent = true,
            )
        }

        settingsGroup(key = "related", title = "İlgili") {
            SettingsNavRow(
                title = "Uygulama geçişi",
                onClick = onOpenAppSwitch,
                summary = "Son uygulamalar paneli, önceki uygulama",
                icon = MerkezIcons.Swap,
            )
        }
    }

    val gestureKey = pickingFor
    if (gestureKey != null) {
        val apps by produceState<List<PickerApp>?>(initialValue = null) {
            value = loadPickerApps(context)
        }
        AppPickerSheet(
            title = "Hangi uygulama açılsın?",
            apps = apps,
            onDismiss = { pickingFor = null },
            onPick = { app ->
                settings.setAppFor(gestureKey, app.id)
                appRevision++
            },
        )
    }
}

/**
 * Eylem listesi: 14 eylem, simgeli ve gruplu. Sıra grup sırasıdır; seçim
 * penceresi aynı gruptaki ardışık seçeneklerin üstüne tek başlık koyuyor.
 */
private fun gestureChoices(): List<Choice<GestureAction>> {
    val system = "Sistem"
    val app = "My Uygulama"
    val other = "Diğer"
    fun c(a: GestureAction, group: String, icon: ImageVector) = Choice(a, a.label, icon = icon, group = group)
    return listOf(
        c(GestureAction.BACK, system, MerkezIcons.Back),
        c(GestureAction.HOME, system, MerkezIcons.Home),
        c(GestureAction.RECENTS, system, MerkezIcons.Recents),
        c(GestureAction.LAST_APP, system, MerkezIcons.Swap),
        c(GestureAction.NOTIFICATIONS, system, MerkezIcons.Bell),
        c(GestureAction.QUICK_SETTINGS, system, MerkezIcons.Settings),
        c(GestureAction.LOCK_SCREEN, system, MerkezIcons.Lock),
        c(GestureAction.SCREENSHOT, system, MerkezIcons.Crop),
        c(GestureAction.POWER_DIALOG, system, PowerIcon),
        c(GestureAction.ASK_SCREEN, app, MerkezIcons.Sparkle),
        c(GestureAction.SCREEN_AGENT, app, MerkezIcons.Agent),
        c(GestureAction.TEXT_SHOT, app, MerkezIcons.TextSize),
        c(GestureAction.OPEN_APP, other, MerkezIcons.Apps),
        c(GestureAction.NONE, other, MerkezIcons.Close),
    )
}

/**
 * Güç menüsü simgesi. Kitte güç simgesi yok; kit dosyasına dokunulmadığı
 * için aynı çizgi diliyle (24 kutu, 1,8 çizgi, yuvarlak uç) burada çiziliyor.
 */
private val PowerIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "KenarGuc",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        addPath(
            pathData = addPathNodes("M12 3.5V11.5M7.2 6.3A7.5 7.5 0 1 0 16.8 6.3"),
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
        )
    }.build()
}

/**
 * Yön ayrımının çizimi: çeyrek daire üzerinde sürüklenen kol. Sayı tek
 * başına hangi parmak hareketinin neye sayılacağını anlatmıyordu; çizim
 * anlatıyor. Sol üst köşe merkez: sağa doğru yatay (içeri), aşağı doğru
 * dikey (yukarı/aşağı). Dokunarak da, sürükleyerek de ayarlanır.
 */
@Composable
private fun AnglePreview(
    angle: Int,
    enabled: Boolean,
    onAngleChange: (Int) -> Unit,
) {
    // İz için outline: outlineVariant zemine karşı 3:1'i tutturmuyordu.
    val track = MaterialTheme.colorScheme.outline
    val accent = MaterialTheme.colorScheme.primary
    val change by rememberUpdatedState(onAngleChange)

    fun angleAt(position: Offset): Int {
        val dx = position.x.coerceAtLeast(1f)
        val dy = position.y.coerceAtLeast(0f)
        val degrees = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble()))
        return degrees.roundToInt().coerceIn(ANGLE_MIN, ANGLE_MAX)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MerkezSpacing.xs),
    ) {
        Canvas(
            modifier = Modifier
                .size(MerkezSizes.touch * 2.5f)
                .semantics {
                    contentDescription = "Yön ayrımı açısı"
                    stateDescription = MerkezFormat.degrees(angle)
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        current = angle.toFloat(),
                        range = ANGLE_MIN.toFloat()..ANGLE_MAX.toFloat(),
                        steps = ANGLE_MAX - ANGLE_MIN - 1,
                    )
                    if (enabled) {
                        setProgress { target ->
                            change(target.roundToInt().coerceIn(ANGLE_MIN, ANGLE_MAX))
                            true
                        }
                    }
                }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { change(angleAt(it)) }
                }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectDragGestures { pointer, _ ->
                        pointer.consume()
                        change(angleAt(pointer.position))
                    }
                },
        ) {
            val radius = size.minDimension
            val line = 2.dp.toPx()
            // Çeyrek daire: yatay (içeri) ve dikey (yukarı/aşağı) kenarlar.
            drawLine(track, Offset.Zero, Offset(radius, 0f), strokeWidth = line)
            drawLine(track, Offset.Zero, Offset(0f, radius), strokeWidth = line)
            drawArc(
                color = track,
                startAngle = 0f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(-radius, -radius),
                size = Size(radius * 2, radius * 2),
                style = Stroke(width = line),
            )
            // Ayrım kolu ve tutamak; tutamak parmağın bulacağı büyüklükte.
            val handle = 12.dp.toPx()
            val reach = radius - handle
            val radians = Math.toRadians(angle.toDouble())
            val end = Offset((reach * cos(radians)).toFloat(), (reach * sin(radians)).toFloat())
            drawLine(accent, Offset.Zero, end, strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(accent, radius = handle, center = end)
        }
        Text(
            text = "Altı: içeri · Üstü: yukarı ya da aşağı",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
