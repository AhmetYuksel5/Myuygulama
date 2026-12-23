package com.ahmety.uygulama.core.database.sync

import com.ahmety.uygulama.core.database.dao.ChangeLogDao
import com.ahmety.uygulama.core.database.dao.EntryDao
import com.ahmety.uygulama.core.database.dao.SyncStateDao
import com.ahmety.uygulama.core.database.entity.ChangeEntityType
import com.ahmety.uygulama.core.database.entity.ChangeLogEntity
import com.ahmety.uygulama.core.database.entity.EntryEntity
import com.ahmety.uygulama.core.database.entity.SyncStateEntity
import com.ahmety.uygulama.core.model.EntryType
import com.ahmety.uygulama.core.model.HighlightRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Tek bir senkron turunun sonucu; ayarlar ekranında gösteriliyor. */
data class SyncOutcome(
    val exportedChanges: Int = 0,
    val importedChanges: Int = 0,
    val skippedChanges: Int = 0,
    /** Gönderilen dosya parçası ve alınan dosya sayısı. */
    val sentParts: Int = 0,
    val receivedFiles: Int = 0,
    val error: SyncError? = null,
    /**
     * Hata yazmada değil, karşı telefonun verisini almada: bağlantı yok ya da
     * erişim reddedildi. Gelen kısım uygulandı, kalanı sonraki turda alınıyor.
     */
    val readFailed: Boolean = false,
) {
    val isSuccess: Boolean get() = error == null
}

enum class SyncError { NO_FOLDER, NO_KEY, DECRYPT_FAILED, WRITE_FAILED }

/** Paylaşılan alana yazılan tek bir değişiklik satırı. */
@Serializable
internal data class SyncRecord(
    val opId: String,
    val seq: Long,
    val entityType: String,
    val entityUuid: String,
    val operation: String,
    val payload: String,
    val createdAt: Long,
    /**
     * İşaretin durduğu kitabın kalıcı kimliği. İşaretin kendi metninde yalnız
     * gönderen telefondaki yerel numara var. İşareti bu telefon açmadıysa boş:
     * numaranın hangi telefona ait olduğu bilinmiyor. Eski sürüm bu alanı atlıyor.
     */
    val sourceUuid: String? = null,
    /**
     * Yalnız dosyanın ilk satırında: bir önceki dosyanın son sıra numarası. Klasörü başka bir
     * uygulama taşıyorsa sonraki dosya öncekinden erken gelebiliyor; aradaki eksik böyle
     * anlaşılıyor. Eski sürüm bu alanı atlıyor.
     */
    val afterSeq: Long? = null,
)

/**
 * Senkron turu: önce kendi değişikliklerimizi dışa yaz, sonra diğer cihazların
 * yazdıklarını içeri al.
 *
 * Dışa yazma önce geliyor; böylece iki cihaz aynı anda senkronlanırsa en fazla
 * bir tur gecikme olur, veri kaybı olmaz.
 */
@Singleton
class SyncEngine @Inject constructor(
    private val changeLogDao: ChangeLogDao,
    private val entryDao: EntryDao,
    private val syncStateDao: SyncStateDao,
    private val applier: ChangeApplier,
    private val crypto: SyncCrypto,
    private val transport: ActiveTransport,
    private val assets: AssetSync,
    private val exportState: SyncExportState,
    private val store: LocalStore,
    private val json: Json,
    @DeviceId private val deviceId: String,
    private val now: Now,
) {

    suspend fun sync(): SyncOutcome = withContext(Dispatchers.IO) {
        // Önce anahtar: anahtarsız telefon ağda görünmüyor ve hata yanlış
        // yere, ağa işaret ediyordu.
        if (!crypto.hasKey()) return@withContext SyncOutcome(error = SyncError.NO_KEY)
        if (!transport.isReady()) return@withContext SyncOutcome(error = SyncError.NO_FOLDER)

        prepareExport()
        val exported = export()
        if (exported < 0) return@withContext SyncOutcome(error = SyncError.WRITE_FAILED)

        // Ağ yolunda kendi dosyalarımızı karşı tarafa burada gönderiyoruz;
        // klasör yolunda yapacak bir şey yok.
        var reached = transport.publish()

        val imported = import()

        // Kitaplar, PDF'ler ve altyazı metinleri. Kayıtlardan sonra
        // geliyor: dosya erken gelse bile onu gösterecek kayıt olmadan
        // kitaplıkta görünmüyor.
        var sent = 0
        var received = 0
        try {
            // Karşı telefon yokken ondaki kitaplar bilinmiyor; hepsi boşuna
            // yeniden hazırlanırdı.
            if (reached) sent = assets.push()
            // Ağ yolunda parçalar önce bu telefona yazılıyor; ikinci gönderim
            // olmayınca yeni kitap ancak bir sonraki eşitlemede ulaşıyordu.
            if (sent > 0) reached = transport.publish()
            received = assets.pull()
        } catch (_: IOException) {
            reached = false
        }

        // Karşı telefon dosyalarını bırakıp gittiyse gelenler alındı ve
        // gönderilecek bir şey yok: bu bir hata değil.
        val nothingMissed = exported == 0 && sent == 0 && imported.applied > 0
        val unreachable = imported.readFailed || (!reached && !nothingMissed)
        SyncOutcome(
            exportedChanges = exported,
            importedChanges = imported.applied,
            skippedChanges = imported.skipped,
            sentParts = sent,
            receivedFiles = received,
            error = when {
                imported.decryptFailed -> SyncError.DECRYPT_FAILED
                !unreachable -> null
                transport.mode == SyncMode.LAN -> SyncError.NO_FOLDER
                else -> SyncError.WRITE_FAILED
            },
            readFailed = unreachable,
        )
    }

    /**
     * Yol ya da anahtar değiştiyse geçmişi baştan gönderilecek yapar.
     *
     * Yeni yer günlük işaretlendikten **sonra** yazılıyor: arada kesilirse iş
     * bir kez daha yapılıyor, geçmiş gönderilmemiş kalmıyor.
     */
    private suspend fun prepareExport() {
        val target = transport.target()
        val key = crypto.fingerprint()
        val plan = planExport(exportState.target, exportState.key, target, key)
        if (!plan.resend) return

        changeLogDao.markAllPending(deviceId)
        changeLogDao.dropSuperseded(deviceId, ChangeEntityType.READING)
        // Saat geri alınmışsa damga küçük çıkar, karşı telefon eski klasörde kalırdı.
        val stamp = maxOf(now.millis(), exportState.logStamp + 1, exportState.filesStamp + 1)
        val saved = exportState.save(
            target = target,
            key = key,
            logStamp = if (plan.newLog) stamp else exportState.logStamp,
            filesStamp = if (plan.newFiles) stamp else exportState.filesStamp,
        )
        if (!saved) return

        // Bu telefonun terk ettiği kopyalar yalnız yer kaplıyor.
        val current = setOf(
            SyncFolders.log(deviceId, exportState.logStamp),
            SyncFolders.files(deviceId, exportState.filesStamp),
        )
        store.folders()
            .filter { SyncFolders.owner(it) == deviceId && it !in current }
            .forEach { store.deleteFolder(it) }
    }

    /** @return yazılan değişiklik sayısı, hata hâlinde -1 */
    private suspend fun export(): Int {
        val folder = SyncFolders.log(deviceId, exportState.logStamp)
        var total = 0
        while (true) {
            val batch = changeLogDao.pendingForExport(deviceId, BATCH_SIZE)
            if (batch.isEmpty()) return total

            val previous = changeLogDao.lastExportedSeq(deviceId) ?: 0L
            val payload = batch.mapIndexed { i, change ->
                val record = change.toRecord(sourceUuidOf(change), afterSeq = previous.takeIf { i == 0 })
                json.encodeToString(SyncRecord.serializer(), record)
            }.joinToString("\n").toByteArray()

            val fileName = fileNameFor(batch.first().seq, batch.last().seq)
            val written = transport.write(folder, fileName, crypto.encrypt(payload))
            if (!written) return -1

            changeLogDao.markExported(batch.map { it.id })
            total += batch.size
            // Toplu iş tam doluysa devam eden veri var demektir.
            if (batch.size < BATCH_SIZE) return total
        }
    }

    /**
     * İşaretin kitabının kalıcı kimliği; işaret değilse ya da burada açılmadıysa null.
     *
     * Karşı telefondan gelen işaretin numarası buradaki kitaba bağlı olmayabilir;
     * o numarayı kimliğe çevirip göndermek, kaydın sahibinde doğru duran işareti
     * başka bir kitaba taşırdı.
     */
    private suspend fun sourceUuidOf(change: ChangeLogEntity): String? {
        if (change.entityType != ChangeEntityType.ENTRY) return null
        if (EntryType.HIGHLIGHT.name !in change.payload) return null
        val entry = decodeEntry(change.payload)?.takeIf { it.type == EntryType.HIGHLIGHT } ?: return null
        val sourceId = HighlightRef.sourceId(entry.source)?.takeIf { it > 0L } ?: return null
        val createdHere = entry.isFirstVersion() ||
            changeLogDao.firstPayload(deviceId, change.entityType, change.entityUuid)
                ?.let(::decodeEntry)?.isFirstVersion() == true
        return if (createdHere) entryDao.getById(sourceId)?.uuid else null
    }

    private fun decodeEntry(payload: String): EntryEntity? =
        runCatching { json.decodeFromString(EntryEntity.serializer(), payload) }.getOrNull()

    /** Kayıt açılırken iki zaman aynı; sonraki her yazma güncellemeyi ilerletiyor. */
    private fun EntryEntity.isFirstVersion(): Boolean = createdAt == updatedAt

    private class ImportOutcome {
        var applied = 0
        var skipped = 0
        var decryptFailed = false
        var readFailed = false
    }

    private suspend fun import(): ImportOutcome {
        val outcome = ImportOutcome()
        try {
            SyncFolders.latest(transport.deviceFolders())
                // Kendi yazdığımızı geri okumaya gerek yok; dosya
                // klasörlerinde de değişiklik günlüğü yok.
                .filter { SyncFolders.owner(it) != deviceId && !SyncFolders.isFiles(it) }
                .forEach { importFrom(it, outcome) }
        } catch (_: IOException) {
            outcome.readFailed = true
        }
        return outcome
    }

    private suspend fun importFrom(remoteDevice: String, outcome: ImportOutcome) {
        val lastApplied = syncStateDao.lastAppliedSeq(remoteDevice) ?: 0L
        var highestSeq = lastApplied

        val files = transport.fileNames(remoteDevice)
            .mapNotNull { name -> parseRange(name)?.let { it to name } }
            // Tamamı zaten uygulanmış dosyaları hiç indirmiyoruz.
            .filter { (range, _) -> range.second > lastApplied }
            .sortedBy { (range, _) -> range.first }
        val ranges = files.map { it.first }

        for ((range, fileName) in files) {
            if (range.second <= highestSeq) continue
            val bytes = transport.read(remoteDevice, fileName)
            if (bytes == null) {
                // Sıradakine geçilirse işaret bu dosyayı da aşıyor ve
                // içindekiler bir daha hiç istenmiyor.
                outcome.readFailed = true
                break
            }
            val plain = crypto.decrypt(bytes)
            if (plain == null) {
                if (coveredByOther(range, ranges)) continue
                outcome.decryptFailed = true
                // Damgalı klasörde tek anahtar var, burada durmak kaybı
                // önlüyor. Eski sürümün klasöründe iki anahtar karışmış
                // olabilir; durmak o telefonu temelli kapatırdı.
                if (SyncFolders.stamp(remoteDevice) > 0L) break
                continue
            }

            val lines = plain.decodeToString()
            val first = lines.lineSequence().firstOrNull { it.isNotBlank() }
                ?.let { runCatching { json.decodeFromString(SyncRecord.serializer(), it) }.getOrNull() }
            if (first != null && waitsForEarlier(first.afterSeq, highestSeq, first.createdAt, now.millis())) {
                // Önceki dosya daha gelmemiş. Bu uygulanırsa işaret onu da aşar, içindekiler
                // bir daha hiç istenmezdi.
                outcome.readFailed = true
                break
            }

            for (line in lines.lineSequence()) {
                if (line.isBlank()) continue
                val record = runCatching {
                    json.decodeFromString(SyncRecord.serializer(), line)
                }.getOrNull() ?: continue

                if (record.seq <= highestSeq) continue
                if (applier.apply(record.entityType, record.payload, record.sourceUuid)) {
                    outcome.applied++
                } else {
                    outcome.skipped++
                }
                highestSeq = record.seq
            }
            if (range.second > highestSeq) highestSeq = range.second

            // Dosya dosya yazılıyor: uzun bir ilk alışverişte sayfadan
            // çıkılırsa kaldığı yerden sürsün.
            syncStateDao.upsert(
                SyncStateEntity(
                    deviceId = remoteDevice,
                    lastAppliedSeq = highestSeq,
                    updatedAt = now.millis(),
                ),
            )
        }
    }

    private fun ChangeLogEntity.toRecord(sourceUuid: String?, afterSeq: Long?) = SyncRecord(
        opId = opId,
        seq = seq,
        entityType = entityType,
        entityUuid = entityUuid,
        operation = operation,
        payload = payload,
        createdAt = createdAt,
        sourceUuid = sourceUuid,
        afterSeq = afterSeq,
    )

    private companion object {
        const val BATCH_SIZE = 500

        /**
         * Dosya adı sıra aralığını taşır: `000000001-000000500.bin`.
         * Sabit genişlikte yazıyoruz ki isme göre sıralama sayıya göre sıralama olsun.
         */
        fun fileNameFor(startSeq: Long, endSeq: Long): String =
            "%09d-%09d.bin".format(startSeq, endSeq)

        fun parseRange(fileName: String): Pair<Long, Long>? {
            val name = fileName.removeSuffix(".bin")
            val parts = name.split("-")
            if (parts.size != 2) return null
            val start = parts[0].toLongOrNull() ?: return null
            val end = parts[1].toLongOrNull() ?: return null
            return start to end
        }
    }
}
