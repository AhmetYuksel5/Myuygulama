package com.ahmety.uygulama.core.database.sync

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Cihazın kendi değişiklik günlüğü; uygulamanın özel alanında.
 *
 * Paylaşılan klasör yolunda bu dosyalar kullanıcının seçtiği klasöre
 * yazılıyordu. Ağ yolunda ortada bir klasör yok: her cihaz kendi
 * dosyalarını kendinde tutuyor ve karşı tarafa doğrudan veriyor.
 */
@Singleton
class LocalStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val root = File(context.filesDir, "senkron")

    fun folders(): List<String> =
        root.listFiles()?.filter { it.isDirectory }?.map { it.name }.orEmpty()

    fun files(folder: String): List<String> {
        if (!safe(folder)) return emptyList()
        return File(root, folder).listFiles()
            ?.filter { it.isFile && !it.name.endsWith(UNFINISHED) }
            ?.map { it.name }
            .orEmpty()
    }

    fun read(folder: String, name: String): ByteArray? {
        if (!safe(folder) || !safe(name)) return null
        val file = File(File(root, folder), name)
        return if (file.isFile) runCatching { file.readBytes() }.getOrNull() else null
    }

    fun write(folder: String, name: String, bytes: ByteArray): Boolean {
        if (!safe(folder) || !safe(name)) return false
        val directory = File(root, folder)
        if (!directory.isDirectory && !directory.mkdirs()) return false
        return writeWhole(File(directory, name), bytes)
    }

    fun deleteFolder(folder: String) {
        if (safe(folder)) runCatching { File(root, folder).deleteRecursively() }
    }

    /**
     * Ad denetimi.
     *
     * Dosya adları ağdan geliyor; ".." ya da eğik çizgi taşıyan bir ad
     * uygulamanın kendi klasörünün dışına yazabilirdi.
     */
    private fun safe(name: String): Boolean =
        name.isNotBlank() && name.none { it == '/' || it == '\\' } && name != "." && name != ".."
}

private const val UNFINISHED = ".yarim"

/**
 * Dosyayı ya bütünüyle yazar ya hiç.
 *
 * Doğrudan yazarken yer biterse ya da süreç ölürse yarım dosya kalıyor ve
 * sonraki turda "zaten var" sayılıyordu; içindeki değişiklikler kayboluyordu.
 * Boyu tutmayan eski dosya da bu yüzden yeniden yazılıyor.
 */
internal fun writeWhole(file: File, bytes: ByteArray): Boolean {
    if (file.isFile && file.length() == bytes.size.toLong()) return true
    val temporary = File(file.parentFile, file.name + UNFINISHED)
    val done = runCatching {
        temporary.writeBytes(bytes)
        temporary.renameTo(file)
    }.getOrDefault(false)
    if (!done) temporary.delete()
    return done
}

/**
 * Aynı ağdaki cihazla doğrudan konuşan taşıyıcı.
 *
 * Kendi yazdıkları [LocalStore]'a gidiyor, karşı tarafınkiler ağdan
 * okunuyor. Senkron motoru arada bir fark görmüyor: onun için iki taşıyıcı
 * da "cihaz klasörleri ve içindeki değişmez dosyalar".
 */
@Singleton
class LanTransport @Inject constructor(
    private val store: LocalStore,
    private val peer: LanPeer,
) : SyncTransport {

    init {
        // Sunucu da aynı dosyaları sunuyor.
        peer.store = store
    }

    private fun partner(): Peer? = peer.peers.value.firstOrNull()

    /**
     * İkinci telefon aranmıyor: o daha önce dosyalarını bırakıp gitmiş
     * olabilir ve onlar yine alınmalı. Karşıya ulaşılamadığını [publish]
     * söylüyor.
     */
    override suspend fun isReady(): Boolean = peer.running.value

    override suspend fun deviceFolders(): List<String> = withContext(Dispatchers.IO) {
        val remote = partner()?.let { peer.folders(it) ?: throw unreachable() }.orEmpty()
        (store.folders() + remote).distinct()
    }

    override suspend fun fileNames(deviceFolder: String): List<String> =
        withContext(Dispatchers.IO) {
            // Burada bir kısmı olsa da karşıya soruluyor: ondan sonra
            // yazdıkları yoksa hiç görülmüyordu.
            val remote = partner()?.let { peer.files(it, deviceFolder) ?: throw unreachable() }.orEmpty()
            (store.files(deviceFolder) + remote).distinct()
        }

    private fun unreachable() = IOException("İkinci telefon cevap vermedi")

    override suspend fun read(deviceFolder: String, fileName: String): ByteArray? =
        withContext(Dispatchers.IO) {
            store.read(deviceFolder, fileName)
                ?: partner()?.let { peer.file(it, deviceFolder, fileName) }
        }

    override suspend fun write(
        deviceFolder: String,
        fileName: String,
        bytes: ByteArray,
    ): Boolean = withContext(Dispatchers.IO) { store.write(deviceFolder, fileName, bytes) }

    /**
     * Kendi dosyalarını karşı tarafa gönderir.
     *
     * Bu olmadan senkron tek yönlü olurdu: karşı tarafın yazdıklarını
     * okurduk ama kendimizinkini ancak o telefon senkrona bastığında
     * verirdik. Tek dokunuşta iki yön de tamamlansın diye.
     */
    override suspend fun publish(): Boolean = withContext(Dispatchers.IO) {
        val target = partner() ?: return@withContext false
        // Listede kalmış ama gitmiş bir telefon: sonraki istekler de
        // zaman aşımını beklemesin.
        if (peer.folders(target) == null) {
            peer.forget(target)
            return@withContext false
        }
        for (folder in SyncFolders.latest(store.folders())) {
            // Karşının kendi dosyaları zaten onda; bıraktığı eski klasörü
            // geri yollamanın anlamı yok.
            if (SyncFolders.owner(folder) == target.id) continue
            val already = peer.files(target, folder)?.toSet() ?: return@withContext false
            // Sırayla: aktarım yarıda kesilince arada boşluk kalmasın. Karşısı
            // boşluğun ötesindekini uygulayınca aradaki bir daha istenmiyor.
            for (name in store.files(folder).sorted()) {
                if (name in already) continue
                val bytes = store.read(folder, name) ?: continue
                if (!peer.send(target, folder, name, bytes)) return@withContext false
            }
        }
        true
    }
}
