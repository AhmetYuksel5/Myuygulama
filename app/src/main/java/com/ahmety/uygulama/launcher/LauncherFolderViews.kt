package com.ahmety.uygulama.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex

private const val FOLDER_COLUMNS = 4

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
    BackHandler { onClose() }
    var cardBounds by remember { mutableStateOf(Rect.Zero) }
    val itemBounds = remember { mutableStateMapOf<String, Rect>() }
    var editingName by remember { mutableStateOf(false) }
    var name by remember(folder.pkg) { mutableStateOf(folder.name) }
    val saveName = {
        editingName = false
        LauncherStore.rename(folder.pkg, name)
    }

    Box(
        Modifier
            .fillMaxSize()
            // Perde burada değil, ekranda ayrı çiziliyor: kartla birlikte büyüyünce ikisi
            // aynı anda açılıyormuş gibi duruyordu; perde yalnız yavaşça beliriyor.
            // Dışarı dokunuş kartı kapatıyor; kartın kendisi dokunuşu yutuyor.
            .pointerInput(Unit) { detectTapGestures { onClose() } },
        contentAlignment = Alignment.Center,
    ) {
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
                BasicTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    textStyle = titleStyle,
                    cursorBrush = SolidColor(Color.White),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { saveName() }),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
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
            folder.children.chunked(FOLDER_COLUMNS).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { child ->
                        key(child.pkg) {
                            FolderEntry(
                                item = child,
                                label = labelOf(child),
                                iconDp = iconDp,
                                modifier = Modifier.weight(1f),
                                onBounds = { itemBounds[child.pkg] = it },
                                onTap = { gesture ->
                                    LauncherPlatform.run(context, child.actionFor(gesture), child.contact)
                                },
                                onDrop = { at ->
                                    if (!cardBounds.contains(at)) {
                                        onClose()
                                        onTakeOut(child.pkg, at.x, at.y)
                                    } else {
                                        val other = itemBounds.entries.firstOrNull { it.key != child.pkg && it.value.contains(at) }?.key
                                        if (other != null) LauncherStore.swapInFolder(folder.pkg, child.pkg, other)
                                    }
                                },
                                // Klasör boşalsa da duruyor (elle kaldırılana dek); kart açık kalıyor.
                                onRemove = { LauncherStore.remove(child.pkg) },
                            )
                        }
                    }
                    repeat(FOLDER_COLUMNS - row.size) { Box(Modifier.weight(1f)) }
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
            val contact = item.contact
            if (contact != null) ContactAvatar(contact, iconDp) else AppIcon(item.pkg, iconDp)
            // Üç nokta yok, sığdığı kadar; taşarsa baştan başlıyor (kullanıcı 2026-12-14).
            var tasti by remember(label) { mutableStateOf(false) }
            Text(
                label,
                color = Color.White,
                fontSize = 12.sp,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                onTextLayout = { if (it.hasVisualOverflow) tasti = true },
                textAlign = if (tasti) TextAlign.Start else TextAlign.Center,
                modifier = Modifier.width((iconDp + 16).dp).padding(top = 4.dp),
            )
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Kaldır") }, onClick = {
                menu = false
                onRemove()
            })
        }
    }
}
