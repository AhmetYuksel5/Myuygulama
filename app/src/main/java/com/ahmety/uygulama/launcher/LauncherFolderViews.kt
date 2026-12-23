package com.ahmety.uygulama.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.rememberMerkezSnackbar

private const val FOLDER_COLUMNS = 4

/** Yazı boyundan satır yüksekliğine kaba oran; yalnız sığar mı hesabında. */
private const val LINE = 1.4f

/**
 * Açık klasör kartı. Dışarı sürüklenen öğe için [onTakeOut] pencere
 * koordinatında parmağın yerini veriyor; ana ekran yerini oradan hesaplıyor,
 * çünkü kart kendi içinde ana ekranın ızgarasını bilmiyor.
 */
@Composable
fun FolderCard(
    folder: HomeItem,
    iconDp: Int,
    labelOf: (HomeItem) -> String,
    onClose: () -> Unit,
    onTakeOut: (id: String, xPx: Float, yPx: Float) -> Unit,
) {
    val context = LocalContext.current
    val snackbar = rememberMerkezSnackbar()
    var cardBounds by remember { mutableStateOf(Rect.Zero) }
    val itemBounds = remember { mutableStateMapOf<String, Rect>() }
    var editingName by remember(folder.pkg) { mutableStateOf(false) }
    var name by remember(folder.pkg) { mutableStateOf(folder.name) }
    val saveName = {
        editingName = false
        LauncherStore.rename(folder.pkg, name)
    }
    // Yazılan ad yalnız klavyenin Bitti tuşuyla kaydoluyordu; dışarı dokununca ve geri
    // tuşunda kayboluyordu.
    val closeCard by rememberUpdatedState {
        if (editingName) saveName()
        onClose()
    }
    BackHandler { closeCard() }
    // Ana tuşu kartı buradan geçmeden kapatıyor.
    DisposableEffect(folder.pkg) {
        onDispose { if (editingName) LauncherStore.rename(folder.pkg, name) }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            // Perde burada değil, ekranda ayrı çiziliyor: kartla birlikte büyüyünce ikisi
            // aynı anda açılıyormuş gibi duruyordu; perde yalnız yavaşça beliriyor.
            // Dışarı dokunuş kartı kapatıyor; kartın kendisi dokunuşu yutuyor.
            .pointerInput(Unit) { detectTapGestures { closeCard() } },
        contentAlignment = Alignment.Center,
    ) {
        // Kaydırma yalnız sığmayınca: kaydıran kutu kenarından kırpıyor, dışarı sürüklenen
        // simge kartın kenarında kayboluyordu.
        val tooTall = with(LocalDensity.current) {
            val rowDp = iconDp + 16 + 12.sp.toDp().value * LINE
            val rows = (folder.children.size + FOLDER_COLUMNS - 1) / FOLDER_COLUMNS
            rows * rowDp + 18.sp.toDp().value * LINE + 12 + 2 * (24 + 16) > maxHeight.value
        }
        Column(
            Modifier
                .padding(24.dp)
                .fillMaxWidth()
                .background(Color(0xF2101114), RoundedCornerShape(24.dp))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .onGloballyPositioned { cardBounds = it.boundsInWindow() }
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val titleStyle = TextStyle(color = Color.White, fontSize = 18.sp, textAlign = TextAlign.Center)
            if (editingName) {
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { focus.requestFocus() }
                BasicTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    textStyle = titleStyle,
                    cursorBrush = SolidColor(Color.White),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { saveName() }),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).focusRequester(focus),
                    decorationBox = { field ->
                        Box(contentAlignment = Alignment.Center) {
                            if (name.isEmpty()) {
                                Text(HomeFolders.DEFAULT_NAME, style = titleStyle.copy(color = Color.White.copy(alpha = 0.5f)))
                            }
                            field()
                        }
                    },
                )
            } else {
                Text(
                    HomeFolders.title(folder),
                    style = titleStyle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                        .clickable { editingName = true },
                )
            }
            Column(if (tooTall) Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()) else Modifier) {
                folder.children.chunked(FOLDER_COLUMNS).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { child ->
                            key(child.pkg) {
                                // Çıkan öğenin eski yeri kalırsa yerine gelen simgeyle yer değiştirme tutmuyordu.
                                DisposableEffect(child.pkg) { onDispose { itemBounds.remove(child.pkg) } }
                                val label = labelOf(child)
                                FolderEntry(
                                    item = child,
                                    label = label,
                                    iconDp = iconDp,
                                    modifier = Modifier.weight(1f),
                                    onBounds = { itemBounds[child.pkg] = it },
                                    onTap = { gesture ->
                                        LauncherPlatform.run(context, child.actionFor(gesture), child.contact)
                                    },
                                    onDrop = { at ->
                                        if (!cardBounds.contains(at)) {
                                            closeCard()
                                            onTakeOut(child.pkg, at.x, at.y)
                                        } else {
                                            val other = itemBounds.entries.firstOrNull { it.key != child.pkg && it.value.contains(at) }?.key
                                            if (other != null) LauncherStore.swapInFolder(folder.pkg, child.pkg, other)
                                        }
                                    },
                                    onTakeOut = {
                                        closeCard()
                                        LauncherStore.edit { HomeFolders.takeOut(it, child.pkg, null) }
                                    },
                                    // Klasör boşalsa da duruyor (elle kaldırılana dek); kart açık kalıyor.
                                    onRemove = {
                                        LauncherStore.remove(child.pkg)?.let { removed ->
                                            snackbar.showUndo("$label kaldırıldı", onUndo = { LauncherStore.restore(removed) })
                                        }
                                    },
                                )
                            }
                        }
                        repeat(FOLDER_COLUMNS - row.size) { Box(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderEntry(
    item: HomeItem,
    label: String,
    iconDp: Int,
    modifier: Modifier,
    onBounds: (Rect) -> Unit,
    onTap: (IconGesture) -> Unit,
    onDrop: (Offset) -> Unit,
    onTakeOut: () -> Unit,
    onRemove: () -> Unit,
) {
    var origin by remember { mutableStateOf(Rect.Zero) }
    var drag by remember { mutableStateOf(Offset.Zero) }
    var lifted by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    Box(
        modifier
            .onGloballyPositioned { origin = it.boundsInWindow(); onBounds(origin) }
            .zIndex(if (lifted) 1f else 0f)
            .graphicsLayer {
                translationX = drag.x
                translationY = drag.y
            }
            .pointerInput(item.pkg) {
                detectTapGestures(
                    onTap = { onTap(IconGesture.TAP) },
                    onDoubleTap = if (item.hasDoubleTap) ({ onTap(IconGesture.DOUBLE) }) else null,
                )
            }
            .pointerInput(item.pkg) {
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        lifted = true
                        drag = Offset.Zero
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        drag += amount
                    },
                    onDragEnd = {
                        // Az kıpırdayan basılı tutuş sürükleme değil, menü isteği sayılıyor.
                        if (drag.getDistance() < 12.dp.toPx()) menu = true else onDrop(origin.center + drag)
                        lifted = false
                        drag = Offset.Zero
                    },
                    onDragCancel = {
                        lifted = false
                        drag = Offset.Zero
                    },
                )
            }
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            ItemPicture(item, iconDp)
            // Üç nokta yok, sığdığı kadar; taşarsa baştan başlıyor (kullanıcı 2026-12-14). İki kelimelik
            // ad ("Hesap Makinesi") ana ekrandaki gibi iki satıra bölünüyor.
            val twoWords = ' ' in label.trim()
            var tasti by remember(label) { mutableStateOf(false) }
            Text(
                label,
                color = Color.White,
                fontSize = 12.sp,
                lineHeight = 14.sp,
                maxLines = if (twoWords) 2 else 1,
                softWrap = twoWords,
                overflow = TextOverflow.Clip,
                onTextLayout = { if (it.hasVisualOverflow) tasti = true },
                textAlign = if (tasti) TextAlign.Start else TextAlign.Center,
                modifier = Modifier.width((iconDp + 16).dp).padding(top = 4.dp),
            )
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text("Klasörden çıkar") },
                leadingIcon = { Icon(MerkezIcons.OpenExternal, null) },
                onClick = {
                    menu = false
                    onTakeOut()
                },
            )
            DropdownMenuItem(
                text = { Text("Kaldır") },
                leadingIcon = { Icon(MerkezIcons.Trash, null) },
                onClick = {
                    menu = false
                    onRemove()
                },
            )
        }
    }
}
