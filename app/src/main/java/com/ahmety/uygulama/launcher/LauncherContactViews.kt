package com.ahmety.uygulama.launcher

import android.Manifest
import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.ahmety.uygulama.core.designsystem.MerkezIcons

/** Harfli yuvarlakların zeminleri: koyu, beyaz yazı her birinde okunuyor. */
private val AvatarPalette = listOf(
    Color(0xFF3F6FB5),
    Color(0xFF2E8B6E),
    Color(0xFFB5603F),
    Color(0xFF8A4FB0),
    Color(0xFFB0476A),
    Color(0xFF5B7A2E),
    Color(0xFF2F7F95),
    Color(0xFF9A7428),
)

/** Kişinin yuvarlak fotoğrafı; yoksa adından renkli zeminde baş harfler. */
@Composable
internal fun ContactAvatar(contact: ContactShortcut, sizeDp: Int) {
    val photo = ContactLinks.rememberPhoto(contact)
    if (photo != null) {
        Image(photo, contentDescription = null, modifier = Modifier.size(sizeDp.dp).clip(CircleShape))
    } else {
        val label = contact.label
        Box(
            Modifier
                .size(sizeDp.dp)
                .clip(CircleShape)
                .background(AvatarPalette[ContactInitials.colorIndex(label, AvatarPalette.size)]),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                ContactInitials.of(contact.name),
                color = Color.White,
                fontSize = (sizeDp * 0.38f).sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

/**
 * Ana sayfaya kişi eklemek: aranabilir kart listesi, çekmeceyle aynı koyu
 * zemin. Rehber izni yoksa açılırken sorulur; aramaya yazılan numara da
 * rehberde olmasa bile eklenebiliyor.
 */
@Composable
internal fun ContactPickerCards(onClose: () -> Unit, onPick: (ContactShortcut) -> Unit) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var granted by remember { mutableStateOf(LauncherPlatform.hasContacts(context)) }
    var contacts by remember { mutableStateOf<List<LauncherContact>?>(null) }
    val keyboard = LocalSoftwareKeyboardController.current
    val activity = context as? Activity
    // Satıra dokunulurken sistem artık sormuyor olabilir; açılıştaki kendiliğinden
    // soru hiç işaretlemiyor, yoksa sayfa durup dururken ayarlara atardı.
    var maybeBlocked by remember { mutableStateOf(false) }
    val canExplain = { activity?.shouldShowRequestPermissionRationale(Manifest.permission.READ_CONTACTS) == true }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        // İki kez reddedilince Android pencereyi göstermeden "hayır" diyor, satır ölü görünüyordu.
        if (!ok && maybeBlocked && !canExplain()) LauncherPlatform.appInfo(context, context.packageName)
        maybeBlocked = false
    }
    // İzin telefon ayarlarından verilip dönülünce liste gelsin.
    LifecycleResumeEffect(Unit) {
        granted = LauncherPlatform.hasContacts(context)
        onPauseOrDispose { }
    }
    LaunchedEffect(Unit) {
        if (!granted) {
            LauncherStore.markContactsAsked()
            ask.launch(Manifest.permission.READ_CONTACTS)
        }
    }
    LaunchedEffect(granted) {
        if (granted) contacts = LauncherPlatform.contacts(context)
    }
    val shown = remember(contacts, query) {
        val all = contacts.orEmpty()
        if (query.isBlank()) {
            all
        } else {
            val digits = LauncherSearch.digits(query)
            val byName = LauncherSearch.rank(all, query) { it.name }
            val byNumber = if (digits.length >= 3) all.filter { LauncherSearch.digits(it.number).contains(digits) } else emptyList()
            (byName + byNumber).distinct()
        }
    }
    // Yazılan şey numaraysa ve rehberde yoksa doğrudan numara olarak eklenebilir.
    val rawNumber = PhoneNumbers.e164Digits(query)?.takeIf {
        query.none { c -> c.isLetter() } && shown.none { c -> PhoneNumbers.same(c.number, query) }
    }
    Box(Modifier.fillMaxSize().background(ZeminOpak)) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
            SearchBox(query, { query = it }, onClose)
            if (granted && contacts == null) {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Vurgu)
                }
            }
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 10.dp, end = 10.dp, bottom = 24.dp),
            ) {
                if (!granted) {
                    item(key = "izin") {
                        PickerRow(
                            title = "Rehber izni ver",
                            subtitle = null,
                            leading = { Icon(MerkezIcons.Lock, null, tint = Yazi, modifier = Modifier.size(24.dp)) },
                            onClick = {
                                maybeBlocked = !canExplain()
                                ask.launch(Manifest.permission.READ_CONTACTS)
                            },
                        )
                    }
                }
                if (rawNumber != null) {
                    item(key = "numara") {
                        val c = ContactShortcut(0, "", "", query.trim())
                        PickerRow(
                            title = query.trim(),
                            subtitle = null,
                            leading = { ContactAvatar(c, 40) },
                            onClick = {
                                keyboard?.hide()
                                onPick(c)
                            },
                        )
                    }
                }
                if (query.isNotBlank() && contacts != null && shown.isEmpty() && rawNumber == null) {
                    item(key = "yok") { NoResult() }
                }
                itemsIndexed(shown, key = { i, p -> "k$i|${p.contactId}|${p.number}" }) { _, person ->
                    val c = ContactShortcut(person.contactId, person.lookupKey, person.name, person.number)
                    PickerRow(
                        title = person.name,
                        subtitle = person.number,
                        leading = { ContactAvatar(c, 40) },
                        onClick = {
                            keyboard?.hide()
                            onPick(c)
                        },
                    )
                }
                item(key = "son") { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

@Composable
private fun PickerRow(title: String, subtitle: String?, leading: @Composable () -> Unit, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(3.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Kart)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { leading() }
        Column(Modifier.weight(1f)) {
            Text(title, color = Yazi, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, color = SolukYazi, fontSize = 13.sp, maxLines = 1)
        }
    }
}
