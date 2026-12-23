package com.ahmety.uygulama.core.database.sync

import com.ahmety.uygulama.core.database.dao.EntryDao
import com.ahmety.uygulama.core.database.dao.HabitDao
import com.ahmety.uygulama.core.database.dao.ReadingProgressDao
import com.ahmety.uygulama.core.database.dao.TagDao
import com.ahmety.uygulama.core.database.dao.TaskDao
import com.ahmety.uygulama.core.database.dao.VocabDao
import com.ahmety.uygulama.core.database.entity.ChangeEntityType
import com.ahmety.uygulama.core.database.entity.EntryEntity
import com.ahmety.uygulama.core.database.entity.VocabProgressEntity
import com.ahmety.uygulama.core.model.EntryType
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class ChangeApplierTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val rows = linkedMapOf<String, EntryEntity>()

    /** Yalnız uygulayıcının kullandığı üç işlem; gerisi çağrılırsa test düşsün. */
    private val entryDao = fake<EntryDao> { method, args ->
        when (method) {
            "getByUuid" -> rows[args[0]]
            "getById" -> rows.values.firstOrNull { it.id == args[0] }
            "upsert" -> {
                val row = args[0] as EntryEntity
                val id = if (row.id > 0L) row.id else (rows.values.maxOfOrNull { it.id } ?: 0L) + 1
                rows[row.uuid] = row.copy(id = id)
                id
            }
            else -> error(method)
        }
    }

    private val applier = ChangeApplier(
        habitDao = fake<HabitDao>(),
        taskDao = fake<TaskDao>(),
        entryDao = entryDao,
        tagDao = fake<TagDao>(),
        vocabDao = fake<VocabDao>(),
        readingProgressDao = fake<ReadingProgressDao>(),
        json = json,
    )

    private fun entry(uuid: String, id: Long, type: EntryType, source: String?, updatedAt: Long = 100L) =
        EntryEntity(
            id = id,
            uuid = uuid,
            type = type,
            title = uuid,
            source = source,
            createdAt = 100L,
            updatedAt = updatedAt,
        )

    private fun apply(entry: EntryEntity, sourceUuid: String?): Boolean = runBlocking {
        applier.apply(
            ChangeEntityType.ENTRY,
            json.encodeToString(EntryEntity.serializer(), entry),
            sourceUuid,
        )
    }

    private fun shelf() {
        rows["kitap"] = entry("kitap", 3L, EntryType.DOCUMENT, "/kitap_1.json")
        rows["baska"] = entry("baska", 12L, EntryType.DOCUMENT, "/kitap_2.json")
    }

    @Test
    fun `isaret bu telefondaki kitaba baglaniyor`() {
        shelf()
        val mark = entry("isaret", 40L, EntryType.HIGHLIGHT, "book:12;color=BLUE;konum=0:1.0-1.5")
        assertTrue(apply(mark, "kitap"))
        assertEquals("book:3;color=BLUE;konum=0:1.0-1.5", rows["isaret"]?.source)
    }

    @Test
    fun `kitap burada yoksa yanlis kitaba baglanmiyor`() {
        shelf()
        assertTrue(apply(entry("isaret", 40L, EntryType.HIGHLIGHT, "book:12;color=BLUE"), "gelmedi"))
        assertEquals("book:0;color=BLUE", rows["isaret"]?.source)
    }

    @Test
    fun `eski surumun kaydi oldugu gibi kaliyor`() {
        shelf()
        assertTrue(apply(entry("isaret", 40L, EntryType.HIGHLIGHT, "book:12;color=BLUE"), null))
        assertEquals("book:12;color=BLUE", rows["isaret"]?.source)
    }

    @Test
    fun `yanlis numarayla gelmis isaret yeniden gelince duzeliyor`() {
        shelf()
        rows["isaret"] = entry("isaret", 50L, EntryType.HIGHLIGHT, "book:12;color=RED", updatedAt = 300L)
        val old = entry("isaret", 40L, EntryType.HIGHLIGHT, "book:12;color=BLUE")
        assertTrue(apply(old, "kitap"))
        // Yerelde yeni olan renk ve zaman duruyor, yalnız kitap düzeliyor.
        assertEquals("book:3;color=RED", rows["isaret"]?.source)
        assertEquals(300L, rows["isaret"]?.updatedAt)
        assertFalse(apply(old, "kitap"))
    }

    @Test
    fun `karsi telefonun duzenlemesi isareti baska kitaba tasimiyor`() {
        shelf()
        rows["isaret"] = entry("isaret", 50L, EntryType.HIGHLIGHT, "book:3;color=BLUE")
        val edited = entry("isaret", 8L, EntryType.HIGHLIGHT, "book:12;color=RED", updatedAt = 200L)
        assertTrue(apply(edited, null))
        assertEquals("book:3;color=RED", rows["isaret"]?.source)
        assertEquals(50L, rows["isaret"]?.id)
    }

    @Test
    fun `kitabi bulamayan telefonun duzenlemesi bagi koparmiyor`() {
        shelf()
        rows["isaret"] = entry("isaret", 50L, EntryType.HIGHLIGHT, "book:3;color=BLUE")
        assertTrue(apply(entry("isaret", 8L, EntryType.HIGHLIGHT, "book:0;color=RED", updatedAt = 200L), null))
        assertEquals("book:3;color=RED", rows["isaret"]?.source)
        // Elle eklenen kelimenin kitabı hiç yok.
        assertTrue(apply(entry("elle", 9L, EntryType.HIGHLIGHT, "manual:0;color=BLUE"), null))
        assertEquals("manual:0;color=BLUE", rows["elle"]?.source)
    }

    @Test
    fun `kitabin kendi kaynagina dokunulmuyor`() {
        shelf()
        val film = entry("film", 9L, EntryType.DOCUMENT, "film:/kitaplar/film_1.json")
        assertTrue(apply(film, null))
        assertEquals("film:/kitaplar/film_1.json", rows["film"]?.source)
        assertFalse(apply(film, null))
    }

    private fun word(updatedAt: Long, dueAt: Long?, box: Int, reviews: Int, deletedAt: Long? = null) =
        VocabProgressEntity(
            word = "serendipity",
            status = "LEARNING",
            updatedAt = updatedAt,
            deletedAt = deletedAt,
            box = box,
            dueAt = dueAt,
            lastReviewedAt = updatedAt,
            introducedAt = updatedAt,
            reviewCount = reviews,
        )

    @Test
    fun `bilemedim karari tekrar tarihini one aliyor`() {
        val merged = mergeVocab(
            local = word(updatedAt = 10L, dueAt = 900L, box = 4, reviews = 6),
            incoming = word(updatedAt = 20L, dueAt = 30L, box = 1, reviews = 5),
        )
        assertEquals(30L, merged.dueAt)
        assertEquals(1, merged.box)
        assertEquals(6, merged.reviewCount)
        assertEquals(10L, merged.introducedAt)
    }

    @Test
    fun `ogrenildi karari eski tarihi geri getirmiyor`() {
        val merged = mergeVocab(
            local = word(updatedAt = 10L, dueAt = 900L, box = 4, reviews = 6),
            incoming = word(updatedAt = 20L, dueAt = null, box = 5, reviews = 7).copy(status = "KNOWN"),
        )
        assertNull(merged.dueAt)
    }

    @Test
    fun `silinip yeniden isaretlenen kelime sifirdan basliyor`() {
        val incoming = word(updatedAt = 20L, dueAt = null, box = 0, reviews = 0)
        assertEquals(incoming, mergeVocab(word(10L, 900L, 4, 6, deletedAt = 10L), incoming))
        assertEquals(incoming, mergeVocab(null, incoming))
    }

    @Test
    fun `kitap kimligi tasimayan eski satir okunuyor`() {
        val line = """{"opId":"a","seq":1,"entityType":"entry","entityUuid":"u",""" +
            """"operation":"UPSERT","payload":"{}","createdAt":5}"""
        assertNull(json.decodeFromString(SyncRecord.serializer(), line).sourceUuid)
    }

    private inline fun <reified T> fake(
        crossinline answer: (String, Array<out Any?>) -> Any? = { method, _ -> error(method) },
    ): T = Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
        answer(method.name, args.orEmpty())
    } as T
}
