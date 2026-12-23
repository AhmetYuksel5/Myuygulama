package com.ahmety.uygulama.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.MerkezSheet
import com.ahmety.uygulama.core.designsystem.MerkezTextField
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Bir simgenin yerine çizilecek şey. */
sealed interface CustomIcon {
    /** Galeriden seçilmiş, filesDir/launcher_icons/<id>.png olarak saklanan resim. */
    data class Image(val id: String) : CustomIcon

    /** Başka bir yüklü uygulamanın simgesi. */
    data class OtherApp(val pkg: String) : CustomIcon
}

/** Kayıt biçimi: satır başına "paket\tf:id" ya da "paket\tp:paket". */
object CustomIcons {
    fun encode(map: Map<String, CustomIcon>): String = map.entries.sortedBy { it.key }.joinToString("\n") { (pkg, icon) ->
        pkg + "\t" + when (icon) {
            is CustomIcon.Image -> "f:" + icon.id
            is CustomIcon.OtherApp -> "p:" + icon.pkg
        }
    }

    // Bozuk satır bütün kaydı düşürmesin; yalnız o satır atlanıyor.
    fun decode(raw: String?): Map<String, CustomIcon> = raw.orEmpty().lineSequence().mapNotNull { line ->
        val pkg = line.substringBefore('\t', "")
        val value = line.substringAfter('\t', "")
        if (pkg.isBlank() || value.length < 3) return@mapNotNull null
        val body = value.substring(2)
        when (value.take(2)) {
            "f:" -> pkg to CustomIcon.Image(body)
            "p:" -> pkg to CustomIcon.OtherApp(body)
            else -> null
        }
    }.toMap()

    fun cacheKey(icon: CustomIcon): String = when (icon) {
        is CustomIcon.Image -> "f:" + icon.id
        is CustomIcon.OtherApp -> icon.pkg
    }
}

object LauncherIconFiles {
    private const val SIZE = 192

    fun file(context: Context, id: String) = File(File(context.filesDir, "launcher_icons"), "$id.png")

    /**
     * Ortadan kare kırpıp 192 piksele indiriyor. Kimlik her seferinde yeni:
     * önbellek anahtarı kimlik olduğu için aynı adla yazsaydık eski resim
     * önbellekten gelmeye devam ederdi.
     */
    suspend fun save(context: Context, pkg: String, uri: Uri): CustomIcon.Image? = withContext(Dispatchers.IO) {
        runCatching {
            val src = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                // Kamera fotoğrafı tam boyda yüzlerce MB tutuyor; zaten 192 px'e inecek,
                // kısa kenarı birkaç katına inerek açmak belleği taşırmıyor.
                val short = minOf(info.size.width, info.size.height)
                val sample = (short / (SIZE * 2)).coerceAtLeast(1)
                d.setTargetSampleSize(sample)
            }
            val side = minOf(src.width, src.height)
            val square = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
            val scaled = Bitmap.createScaledBitmap(square, SIZE, SIZE, true)
            val id = pkg.replace(Regex("[^A-Za-z0-9._]"), "_") + "_" + System.currentTimeMillis()
            val out = file(context, id)
            out.parentFile?.mkdirs()
            out.outputStream().use { scaled.compress(Bitmap.CompressFormat.PNG, 100, it) }
            CustomIcon.Image(id)
        }.getOrNull()
    }

    /** Hazır bir resim (sabitlenen kısayolun simgesi) dosyaya. */
    fun saveBitmap(context: Context, pkg: String, bitmap: Bitmap): CustomIcon.Image? = runCatching {
        val id = pkg.replace(Regex("[^A-Za-z0-9._]"), "_") + "_" + System.currentTimeMillis()
        val out = file(context, id)
        out.parentFile?.mkdirs()
        out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        CustomIcon.Image(id)
    }.getOrNull()

    /** Eski resim dosyası artık kullanılmıyorsa yer kaplamasın. */
    fun deleteUnused(context: Context, old: CustomIcon?) {
        if (old is CustomIcon.Image) runCatching { file(context, old.id).delete() }
    }
}

/** "Simgeyi değiştir" alt penceresi. */
@Composable
fun ChangeIconSheet(pkg: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pickingApp by remember { mutableStateOf(false) }
    fun apply(icon: CustomIcon?) {
        val old = LauncherStore.customIcons.value[pkg]
        LauncherStore.setCustomIcon(pkg, icon)
        if (old != icon) LauncherIconFiles.deleteUnused(context, old)
        onDismiss()
    }
    // Kısayolun asıl simgesi yalnız kaydettiğimiz resim: önce sistemden yeniden okunuyor,
    // okunamazsa eldeki resim silinmiyor. Yarıda kesilirse yeni dosya sahipsiz kalmasın.
    var reading by remember { mutableStateOf(false) }
    fun restoreShortcutIcon() {
        if (reading) return
        reading = true
        scope.launch {
            withContext(NonCancellable) {
                val fresh = withContext(Dispatchers.IO) { reloadShortcutIcon(context, pkg) }
                if (fresh != null) {
                    apply(fresh)
                } else {
                    Toast.makeText(context, "Simge alınamadı", Toast.LENGTH_SHORT).show()
                    onDismiss()
                }
            }
        }
    }
    if (pickingApp) {
        AppIconPicker(onDismiss = onDismiss, onPick = { apply(CustomIcon.OtherApp(it)) })
        return
    }
    MerkezSheet(onDismiss = onDismiss, title = "Simgeyi değiştir", edgeToEdge = true) {
        SheetRow(MerkezIcons.Image, "Galeriden") {
            onDismiss()
            LauncherIconPickActivity.open(context, pkg)
        }
        SheetRow(MerkezIcons.Apps, "Başka uygulamanın simgesi") { pickingApp = true }
        SheetRow(MerkezIcons.Refresh, "Asıl simge") { if (pkg.startsWith(PinnedShortcuts.PREFIX)) restoreShortcutIcon() else apply(null) }
    }
}

@Composable
private fun SheetRow(icon: ImageVector, title: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(icon, null)
        Text(title)
    }
}

@Composable
private fun AppIconPicker(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val context = LocalContext.current
    var apps by remember { mutableStateOf(emptyList<LauncherApp>()) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { apps = LauncherPlatform.apps(context) }
    MerkezSheet(onDismiss = onDismiss, title = "Başka uygulamanın simgesi", edgeToEdge = true, scrollable = false) {
        MerkezTextField(
            value = query,
            onValueChange = { query = it },
            label = "Ara",
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        )
        val shown = remember(apps, query) {
            if (query.isBlank()) apps else LauncherSearch.rank(apps, query) { it.label }
        }
        LazyColumn(Modifier.heightIn(max = 480.dp)) {
            items(shown, key = { it.pkg }) { app ->
                Row(
                    Modifier.fillMaxWidth().clickable { onPick(app.pkg) }.padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // Asıl simge gösteriliyor: listede özel simge çıksaydı neyin seçildiği karışırdı.
                    val bmp = LauncherPlatform.rememberIcon(app.pkg, original = true)
                    if (bmp != null) Image(bmp, null, Modifier.size(36.dp))
                    Text(app.label)
                }
            }
        }
    }
}
