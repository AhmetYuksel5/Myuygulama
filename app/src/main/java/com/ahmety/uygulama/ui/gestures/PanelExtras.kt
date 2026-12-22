package com.ahmety.uygulama.ui.gestures

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ahmety.uygulama.core.designsystem.MerkezIcons
import com.ahmety.uygulama.core.designsystem.SettingsActionRow
import com.ahmety.uygulama.core.designsystem.SettingsSwitchRow
import com.ahmety.uygulama.feature.gestures.PanelWidgets
import com.ahmety.uygulama.launcher.WidgetPicker
import kotlin.math.roundToInt

/**
 * Yüzen butonun panelinde kısayolların üstünde duranlar: takvim barı ve widget'lar
 * (kullanıcı 2026-12-22). Widget ekleme başlatıcıdaki gibi: seçici, bir kerelik
 * "izin ver" ekranı, varsa widget'ın kendi kurulum ekranı.
 */
@Composable
internal fun PanelExtrasRows() {
    val context = LocalContext.current
    var calendar by remember { mutableStateOf(PanelWidgets.calendarOn(context)) }
    var entries by remember { mutableStateOf(PanelWidgets.entries(context)) }
    var picking by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<PanelWidgets.Entry?>(null) }
    // Ekleme sürerken ayrılan kimlik ve ilk boy; izin ve kurulum ekranları dönünce tamamlanıyor.
    var pending by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    fun refresh() {
        entries = PanelWidgets.entries(context)
    }

    fun cancel() {
        pending?.let { (id, _) -> runCatching { PanelWidgets.host(context).deleteAppWidgetId(id) } }
        pending = null
    }

    fun finish() {
        val (id, h) = pending ?: return
        pending = null
        PanelWidgets.add(context, id, h)
        refresh()
    }

    val configure = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) finish() else cancel()
    }

    fun configureOrFinish() {
        val (id, _) = pending ?: return
        val info = PanelWidgets.manager(context).getAppWidgetInfo(id)
        if (info == null) {
            cancel()
            return
        }
        val optional = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0
        if (info.configure == null || optional) {
            finish()
            return
        }
        val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
            .setComponent(info.configure)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        // Kurulum ekranı açılamazsa widget yine konuyor; çoğu varsayılanla çalışır.
        if (runCatching { configure.launch(intent) }.isFailure) finish()
    }

    val bind = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) configureOrFinish() else cancel()
    }

    fun begin(info: AppWidgetProviderInfo) {
        cancel()
        val id = runCatching { PanelWidgets.host(context).allocateAppWidgetId() }.getOrNull() ?: return
        val density = context.resources.displayMetrics.density
        val h = (info.minHeight / density).roundToInt().coerceIn(MIN_H, MAX_H)
        pending = id to h
        val bound = runCatching {
            PanelWidgets.manager(context).bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null)
        }.getOrDefault(false)
        if (bound) {
            configureOrFinish()
        } else {
            val ask = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
            if (runCatching { bind.launch(ask) }.isFailure) cancel()
        }
    }

    SettingsSwitchRow(
        title = "Takvim barı",
        icon = MerkezIcons.Calendar,
        checked = calendar,
        onCheckedChange = {
            calendar = it
            PanelWidgets.setCalendarOn(context, it)
        },
    )
    entries.forEach { e ->
        SettingsActionRow(
            title = remember(e.id) { PanelWidgets.label(context, e.id) },
            icon = MerkezIcons.Apps,
            onClick = { editing = e },
        )
    }
    SettingsActionRow(title = "Widget ekle", icon = MerkezIcons.Add, onClick = { picking = true })

    if (picking) {
        Dialog(
            onDismissRequest = { picking = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            WidgetPicker(
                onClose = { picking = false },
                onPick = { info ->
                    picking = false
                    begin(info)
                },
            )
        }
    }

    editing?.let { e ->
        var h by remember(e.id) { mutableFloatStateOf(e.heightDp.toFloat()) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(PanelWidgets.label(context, e.id)) },
            text = {
                Slider(value = h, onValueChange = { h = it }, valueRange = MIN_H.toFloat()..MAX_H.toFloat())
            },
            confirmButton = {
                TextButton(onClick = {
                    PanelWidgets.setHeight(context, e.id, h.roundToInt())
                    editing = null
                    refresh()
                }) { Text("Kaydet") }
            },
            dismissButton = {
                TextButton(onClick = {
                    PanelWidgets.remove(context, e.id)
                    editing = null
                    refresh()
                }) { Text("Kaldır") }
            },
        )
    }
}

private const val MIN_H = 80
private const val MAX_H = 420
