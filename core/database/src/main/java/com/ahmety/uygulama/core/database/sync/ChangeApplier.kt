package com.ahmety.uygulama.core.database.sync

import com.ahmety.uygulama.core.database.dao.ReadingProgressDao
import com.ahmety.uygulama.core.database.dao.EntryDao
import com.ahmety.uygulama.core.database.dao.HabitDao
import com.ahmety.uygulama.core.database.dao.TagDao
import com.ahmety.uygulama.core.database.dao.TaskDao
import com.ahmety.uygulama.core.database.dao.VocabDao
import com.ahmety.uygulama.core.database.entity.ReadingProgressEntity
import com.ahmety.uygulama.core.database.entity.ChangeEntityType
import com.ahmety.uygulama.core.database.entity.EntryEntity
import com.ahmety.uygulama.core.database.entity.HabitCheckEntity
import com.ahmety.uygulama.core.database.entity.HabitEntity
import com.ahmety.uygulama.core.database.entity.TagEntity
import com.ahmety.uygulama.core.database.entity.TaskEntity
import com.ahmety.uygulama.core.database.entity.TaskListEntity
import com.ahmety.uygulama.core.database.entity.VocabProgressEntity
import com.ahmety.uygulama.core.model.EntryType
import com.ahmety.uygulama.core.model.HighlightRef
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Karşı cihazdan gelen değişikliği yerel veritabanına uygular.
 *
 * İki kural her tipte aynı:
 *
 * 1. **Yerel `id` korunur.** Otomatik artan `id` cihaza özeldir; gelen kaydın
 *    id'sini olduğu gibi yazmak yerel satırları birbirine karıştırırdı.
 *    Eşleştirme her zaman `uuid` üzerinden yapılır.
 * 2. **Son yazan kazanır.** `updatedAt` büyük olan uygulanır. Eşitlik hâlinde
 *    iki cihazın da aynı sonuca varması için deterministik bir tie-break
 *    kullanılır (payload metinlerinin karşılaştırılması) — yoksa cihazlar
 *    birbirinin üzerine sonsuza kadar yazabilirdi.
 */
@Singleton
class ChangeApplier @Inject constructor(
    private val habitDao: HabitDao,
    private val taskDao: TaskDao,
    private val entryDao: EntryDao,
    private val tagDao: TagDao,
    private val vocabDao: VocabDao,
    private val readingProgressDao: ReadingProgressDao,
    private val json: Json,
) {

    /** [sourceUuid]: işaretin kitabının kalıcı kimliği ([SyncRecord.sourceUuid]). */
    suspend fun apply(
        entityType: String,
        payload: String,
        sourceUuid: String? = null,
    ): Boolean = try {
        when (entityType) {
            ChangeEntityType.HABIT -> applyHabit(payload)
            ChangeEntityType.HABIT_CHECK -> applyHabitCheck(payload)
            TASK_LIST -> applyTaskList(payload)
            TASK -> applyTask(payload)
            ChangeEntityType.ENTRY -> applyEntry(payload, sourceUuid)
            ChangeEntityType.TAG -> applyTag(payload)
            ChangeEntityType.VOCAB -> applyVocab(payload)
            ChangeEntityType.READING -> applyReading(payload)
            else -> false
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    private suspend fun applyHabit(payload: String): Boolean {
        val incoming = json.decodeFromString(HabitEntity.serializer(), payload)
        val local = habitDao.getByUuid(incoming.uuid)
        if (local != null && !incoming.wins(local.updatedAt, payload, local.serialized())) return false
        habitDao.upsert(incoming.copy(id = local?.id ?: 0L))
        return true
    }

    private suspend fun applyHabitCheck(payload: String): Boolean {
        val incoming = json.decodeFromString(HabitCheckEntity.serializer(), payload)
        val local = habitDao.getCheck(incoming.habitUuid, incoming.date)
        // Birincil anahtar (alışkanlık, gün) olduğu için id sorunu yok.
        if (local != null && incoming.updatedAt < local.updatedAt) return false
        habitDao.upsertCheck(incoming)
        return true
    }

    private suspend fun applyTaskList(payload: String): Boolean {
        val incoming = json.decodeFromString(TaskListEntity.serializer(), payload)
        val local = taskDao.getListByUuid(incoming.uuid)
        if (local != null && !incoming.wins(local.updatedAt, payload, local.serialized())) return false
        taskDao.upsertList(incoming.copy(id = local?.id ?: 0L))
        return true
    }

    private suspend fun applyTask(payload: String): Boolean {
        val incoming = json.decodeFromString(TaskEntity.serializer(), payload)
        val local = taskDao.getByUuid(incoming.uuid)
        if (local != null && !incoming.wins(local.updatedAt, payload, local.serialized())) return false
        taskDao.upsert(incoming.copy(id = local?.id ?: 0L))
        return true
    }

    private suspend fun applyEntry(payload: String, sourceUuid: String?): Boolean {
        val received = json.decodeFromString(EntryEntity.serializer(), payload)
        val local = entryDao.getByUuid(received.uuid)
        val linkedId = linkedSourceId(received, local, sourceUuid)
        val incoming = received.copy(
            id = local?.id ?: 0L,
            source = received.source?.let { source ->
                if (linkedId == null) source else HighlightRef.withSourceId(source, linkedId)
            },
        )
        if (local != null &&
            !incoming.wins(local.updatedAt, incoming.serialized(), local.serialized())
        ) {
            return repairLink(local, sourceUuid, linkedId)
        }
        entryDao.upsert(incoming)
        return true
    }

    /**
     * İşaretin bağlı olduğu kitabın **bu telefondaki** numarası; null ise
     * gelen numara olduğu gibi kalıyor.
     *
     * İşaretin içindeki numara gönderen telefonun; olduğu gibi yazılınca
     * işaret başka bir kitapta görünüyor, o kitap silinince o da siliniyordu.
     * Kimlik gelmediyse burada bilinen numara korunuyor: bir işaretin kitabı
     * sonradan değişmiyor.
     */
    private suspend fun linkedSourceId(
        received: EntryEntity,
        local: EntryEntity?,
        sourceUuid: String?,
    ): Long? {
        if (received.type != EntryType.HIGHLIGHT) return null
        val foreign = HighlightRef.sourceId(received.source) ?: return null
        val known = local?.let { HighlightRef.sourceId(it.source) }
        // Karşı telefon kitabı bulamayıp 0 yazmış olabilir; buradaki bağ kopmasın.
        if (foreign <= 0L) return known?.takeIf { it > 0L }
        if (sourceUuid != null) {
            entryDao.getByUuid(sourceUuid)?.let { return it.id }
        }
        // 0 hiçbir kitabın numarası değil; yanlış kitapta görünmektense kitapsız.
        return known ?: if (sourceUuid != null) 0L else null
    }

    /** Eskiden yanlış numarayla gelmiş işareti kitabına bağlar; kaydın geri kalanı yerelde yeni. */
    private suspend fun repairLink(local: EntryEntity, sourceUuid: String?, linkedId: Long?): Boolean {
        if (sourceUuid == null || linkedId == null) return false
        val source = local.source ?: return false
        val fixed = HighlightRef.withSourceId(source, linkedId)
        if (fixed == source) return false
        entryDao.upsert(local.copy(source = fixed))
        return true
    }

    private suspend fun applyTag(payload: String): Boolean {
        val incoming = json.decodeFromString(TagEntity.serializer(), payload)
        // Etiketin adı benzersiz; aynı adlı etiket zaten varsa yenisini yazmıyoruz.
        if (tagDao.findByUuid(incoming.uuid) != null) return false
        if (tagDao.findByName(incoming.name) != null) return false
        tagDao.insert(incoming.copy(id = 0L))
        return true
    }

    /**
     * Kaldığın yer: geç olan kazanıyor.
     *
     * Birleştirme yok, çünkü "daha ileride olan kazansın" yanlış olurdu —
     * kitabı baştan okumaya başlamak da geçerli bir hareket.
     */
    private suspend fun applyReading(payload: String): Boolean {
        val incoming = json.decodeFromString(ReadingProgressEntity.serializer(), payload)
        val local = readingProgressDao.get(incoming.entryUuid)
        if (local != null && incoming.updatedAt <= local.updatedAt) return false
        readingProgressDao.upsert(incoming)
        return true
    }

    private suspend fun applyVocab(payload: String): Boolean {
        val incoming = json.decodeFromString(VocabProgressEntity.serializer(), payload)
        val local = vocabDao.getIncludingDeleted(incoming.word)
        // word birincil anahtar; id sorunu yok, sadece zaman karşılaştırması.
        if (local != null && incoming.updatedAt < local.updatedAt) return false
        val merged = mergeVocab(local, incoming)
        vocabDao.upsert(merged)
        return true
    }

    private fun EntryEntity.serialized(): String = json.encodeToString(EntryEntity.serializer(), this)

    private fun HabitEntity.serialized(): String = json.encodeToString(HabitEntity.serializer(), this)
    private fun TaskEntity.serialized(): String = json.encodeToString(TaskEntity.serializer(), this)
    private fun TaskListEntity.serialized(): String =
        json.encodeToString(TaskListEntity.serializer(), this)

    private companion object {
        const val TASK = "task"
        const val TASK_LIST = "task_list"
    }
}

/**
 * Kelime ilerlemesi tekrar programını da taşıyor; "son yazan kazanır" tek
 * başına yetmiyor: iki telefonda birden çalışılan kelimenin sayaçları geri
 * gitmemeli.
 *
 * Sıradaki tekrar tarihi ise yeni kararın kendisi. Eskiden büyük olan
 * alınıyordu ve "bilemedim" öteki telefonda hiç görünmüyor, kelime aylar
 * sonraki eski tarihinde kalıyordu. Burada silinmiş kelime sıfırdan başlıyor.
 */
internal fun mergeVocab(
    local: VocabProgressEntity?,
    incoming: VocabProgressEntity,
): VocabProgressEntity {
    if (local == null || local.deletedAt != null) return incoming
    return incoming.copy(
        reviewCount = maxOf(incoming.reviewCount, local.reviewCount),
        lapseCount = maxOf(incoming.lapseCount, local.lapseCount),
        revealCount = maxOf(incoming.revealCount, local.revealCount),
        introducedAt = listOfNotNull(incoming.introducedAt, local.introducedAt).minOrNull(),
        // FSRS sayıları yeni olanın; gelen kayıt eski sürümden
        // geliyorsa (sayısız) buradakiler kaybolmasın.
        stability = incoming.stability ?: local.stability,
        difficulty = incoming.difficulty ?: local.difficulty,
    )
}

/**
 * Gelen kayıt yerelin yerine geçmeli mi?
 *
 * Zaman damgaları eşitse metinleri karşılaştırıyoruz; keyfi ama **deterministik**
 * bir kural, ve iki cihazda da aynı cevabı verdiği için ikisi de aynı sonuca varır.
 */
private fun Any.wins(
    localUpdatedAt: Long,
    incomingPayload: String,
    localPayload: String,
): Boolean {
    val incomingUpdatedAt = when (this) {
        is EntryEntity -> updatedAt
        is HabitEntity -> updatedAt
        is TaskEntity -> updatedAt
        is TaskListEntity -> updatedAt
        else -> return false
    }
    return when {
        incomingUpdatedAt > localUpdatedAt -> true
        incomingUpdatedAt < localUpdatedAt -> false
        else -> incomingPayload > localPayload
    }
}
