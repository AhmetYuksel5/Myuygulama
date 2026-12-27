package com.ahmety.uygulama.ui.nature

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ahmety.uygulama.core.ai.AiResult
import com.ahmety.uygulama.core.ai.NatureClient
import com.ahmety.uygulama.core.ai.NatureKind
import com.ahmety.uygulama.core.ai.NatureReport
import com.ahmety.uygulama.core.ai.natureReport
import com.ahmety.uygulama.ui.permissions.hasPermission
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt

/** Bir çekim. [answer] boşsa henüz tanınmadı (internet yoktu ya da hata oldu). */
data class NatureRecord(
    val id: Long,
    val kind: NatureKind,
    val place: String,
    val answer: JSONObject?,
    val photo: File,
) {
    val report: NatureReport? = answer?.let { runCatching { natureReport(kind, it) }.getOrNull() }
}

data class NatureUiState(
    val configured: Boolean = true,
    val records: List<NatureRecord> = emptyList(),
    val openId: Long? = null,
    val busy: Boolean = false,
    val error: String? = null,
) {
    val open: NatureRecord? get() = records.firstOrNull { it.id == openId }
}

/**
 * Doğa sayfası. Kayıtlar telefonda, `files/doga` içinde: her çekim bir
 * fotoğraf ve aynı adlı bir JSON. Fotoğraf cevaptan önce yazılıyor; dağda
 * internet yokken çekilen kaybolmasın, sonra tanıtılabilsin.
 */
@HiltViewModel
class NatureViewModel @Inject constructor(
    private val client: NatureClient,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val folder = File(context.filesDir, "doga")
    private val _state = MutableStateFlow(NatureUiState(configured = client.configured))
    val state: StateFlow<NatureUiState> = _state.asStateFlow()
    private var job: Job? = null

    init {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { readAll() }
            _state.update { now ->
                now.copy(records = (now.records + saved).distinctBy { it.id }.sortedByDescending { it.id })
            }
        }
    }

    fun refresh() = _state.update { it.copy(configured = client.configured) }

    fun open(id: Long) {
        job?.cancel()
        _state.update { it.copy(openId = id, busy = false, error = null) }
    }

    fun close() {
        job?.cancel()
        _state.update { it.copy(openId = null, busy = false, error = null) }
    }

    fun delete(id: Long) {
        if (_state.value.openId == id) close()
        _state.update { now -> now.copy(records = now.records.filterNot { it.id == id }) }
        viewModelScope.launch(Dispatchers.IO) {
            File(folder, "$id.jpg").delete()
            File(folder, "$id.json").delete()
        }
    }

    /** @param here fotoğraf şimdi mi çekildi; galeridekinin yeri bilinmediği için konum eklenmiyor. */
    fun add(uri: Uri, kind: NatureKind, here: Boolean) {
        job?.cancel()
        _state.update { it.copy(openId = null, busy = true, error = null) }
        job = viewModelScope.launch {
            val record = withContext(Dispatchers.IO) {
                runCatching {
                    val id = System.currentTimeMillis()
                    val photo = File(folder.apply { mkdirs() }, "$id.jpg")
                    shrink(uri, photo)
                    NatureRecord(id, kind, if (here) place() else "", null, photo).also(::write)
                }.getOrNull()
            }
            if (record == null) {
                _state.update { it.copy(busy = false, error = "Fotoğraf okunamadı.") }
                return@launch
            }
            _state.update { it.copy(records = listOf(record) + it.records, openId = record.id) }
            identify(record)
        }
    }

    fun retry(tests: String = "", chosen: Int? = null) {
        val record = _state.value.open ?: return
        job?.cancel()
        _state.update { it.copy(busy = true, error = null) }
        job = viewModelScope.launch { identify(record, tests, chosen) }
    }

    private suspend fun identify(record: NatureRecord, tests: String = "", chosen: Int? = null) {
        val bytes = withContext(Dispatchers.IO) { runCatching { record.photo.readBytes() }.getOrNull() }
        if (bytes == null) {
            _state.update { it.copy(busy = false, error = "Fotoğraf okunamadı.") }
            return
        }
        when (val result = client.identify(record.kind, bytes, record.place, tests, record.answer, chosen)) {
            is AiResult.Failed -> _state.update { it.copy(busy = false, error = result.reason) }
            is AiResult.Ok -> {
                val done = record.copy(answer = result.value)
                if (done.report == null) {
                    val what = if (record.kind == NatureKind.PLANT) "bitki" else "taş"
                    _state.update { it.copy(busy = false, error = "Fotoğrafta tanınan bir $what yok.") }
                    return
                }
                withContext(Dispatchers.IO) { runCatching { write(done) } }
                _state.update { now ->
                    now.copy(busy = false, records = now.records.map { if (it.id == done.id) done else it })
                }
            }
        }
    }

    private fun write(record: NatureRecord) {
        val json = JSONObject().put("kind", record.kind.id).put("place", record.place)
        record.answer?.let { json.put("answer", it) }
        File(folder, "${record.id}.json").writeText(json.toString())
    }

    private fun readAll(): List<NatureRecord> =
        folder.listFiles { file -> file.extension == "json" }.orEmpty().mapNotNull { file ->
            runCatching {
                val json = JSONObject(file.readText())
                NatureRecord(
                    id = file.nameWithoutExtension.toLong(),
                    kind = NatureKind.fromId(json.optString("kind")),
                    place = json.optString("place"),
                    answer = json.optJSONObject("answer"),
                    photo = File(folder, "${file.nameWithoutExtension}.jpg"),
                )
            }.getOrNull()
        }

    /** Uzun kenar 1600: Pl@ntNet kısa kenarda 800'ün altını önermiyor, fazlası yalnız yükleme süresi. */
    private fun shrink(uri: Uri, target: File) {
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val scale = 1600f / maxOf(info.size.width, info.size.height)
            if (scale < 1f) {
                decoder.setTargetSize(
                    (info.size.width * scale).roundToInt().coerceAtLeast(1),
                    (info.size.height * scale).roundToInt().coerceAtLeast(1),
                )
            }
        }
        target.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        bitmap.recycle()
    }

    /**
     * "İlçe, İl" ya da boş. Son bilinen konum yetiyor: yeni ölçüm beklemek
     * sonucu geciktirirdi, ilçe düzeyinde fark etmiyor. Üç saatten eskisi
     * başka bir yöreye ait olabileceği için kullanılmıyor.
     */
    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun place(): String = runCatching {
        if (!context.hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)) return@runCatching ""
        val manager = context.getSystemService(LocationManager::class.java)
        val last: Location = manager.getProviders(true)
            .mapNotNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }
            .filter { System.currentTimeMillis() - it.time < 3 * 60 * 60 * 1000L }
            .maxByOrNull { it.time } ?: return@runCatching ""
        val address = Geocoder(context, Locale.forLanguageTag("tr"))
            .getFromLocation(last.latitude, last.longitude, 1)?.firstOrNull() ?: return@runCatching ""
        listOfNotNull(address.subAdminArea, address.adminArea).distinct().joinToString(", ")
    }.getOrDefault("")
}
