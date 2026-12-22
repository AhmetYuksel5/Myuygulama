package com.ahmety.uygulama.feature.vocab

import android.content.Context
import com.ahmety.uygulama.core.ai.WordInfo
import com.ahmety.uygulama.core.model.Collocation
import com.ahmety.uygulama.core.model.VocabWord
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ConcurrentHashMap
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Yapay zekâyla doldurulan kelime bilgisi.
 *
 * Kitaptan gelen kelimelerin sözlükte karşılığı yok; bir kez üretilip burada
 * saklanıyor ki her açılışta yeniden istek gitmesin. Veritabanı şeması
 * değişmesin diye uygulamanın kendi dosyasında JSON olarak duruyor.
 */
@Singleton
class WordEnrichmentStore @Inject constructor(
    @ApplicationContext context: Context,
) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * Bellek önbelleği: deste her hesaplandığında kelime başına bir dosya
     * okuması yapılıyordu ve bu iş ana iş parçacığında dönüyor.
     */
    private val cache = ConcurrentHashMap<String, VocabWord>()
    private val missing = ConcurrentHashMap.newKeySet<String>()
    private val lock = Any()

    /**
     * [shared]: eski anahtarı başka bir kartla ortak olabilir mi
     * ([WordStoreKey.legacy]). Kart listesi elde değilse I içeren kelimede
     * temkinli davranılıyor.
     */
    fun get(word: String, shared: Boolean = 'I' in word): VocabWord? {
        val key = WordStoreKey.of(word)
        cache[key]?.let { return it }
        return synchronized(lock) { read(word, key, shared) }
    }

    /**
     * Dosyadan okuma. Kilitli: liste arka planda kuruluyor; aynı anda silinen kaydın
     * okunmuş hâli belleğe geri yazılmasın.
     */
    private fun read(word: String, key: String, shared: Boolean): VocabWord? {
        cache[key]?.let { return it }
        val probe = key + "|" + WordStoreKey.legacy(word, shared).orEmpty()
        if (probe in missing) return null
        val found = WordStoreKey.find(word, shared) { prefs.getString(it, null) }
        val raw = found.raw
        if (raw == null) {
            missing.add(probe)
            return null
        }
        found.movedFrom?.let { old ->
            // Eski anahtardaki bilgi bu kartın: yeni anahtara taşınıyor ki bir
            // daha başka kartla karışmasın.
            prefs.edit().putString(key, raw).remove(old).apply()
        }
        return runCatching {
            val json = JSONObject(raw)
            // Türkçe anlamın yerine Farsça gelmiş kart (kullanıcı 2026-12-10,
            // "unbedingt"): anlam Arap harfiyle yazılmışsa kart bozuk sayılıyor,
            // dokununca yeniden getiriliyor. İçinde Latin harfi de varsa elle yazılmış
            // Türkçe anlamdır; kart notlarıyla birlikte duruyor.
            if (isForeignMeaning(json.optString("t"))) return null
            VocabWord(
                word = word,
                meaning = json.optString("t"),
                definition = json.optString("d"),
                reading = json.optString("y"),
                examples = json.optJSONArray("e").toList(),
                related = json.optJSONArray("r").toList(),
                synonyms = json.optJSONArray("s").toList(),
                antonyms = json.optJSONArray("a").toList(),
                root = json.optString("k"),
                family = json.optJSONArray("f").toList(),
                confusions = json.optJSONArray("x").toList(),
                answers = json.optJSONArray("n").toList(),
                collocations = json.optJSONArray("c").toCollocations(),
                language = json.optString("l"),
            )
        }.getOrNull()?.also { cache[key] = it }
    }

    fun put(info: WordInfo) {
        val json = JSONObject().apply {
            put("t", info.meaning)
            put("d", info.definition)
            put("y", info.reading)
            put("l", info.language)
            put("e", JSONArray().apply { info.examples.forEach { put(it) } })
            put("r", JSONArray().apply { info.related.forEach { put(it) } })
            put("s", JSONArray().apply { info.synonyms.forEach { put(it) } })
            put("a", JSONArray().apply { info.antonyms.forEach { put(it) } })
            put("k", info.root)
            put("f", JSONArray().apply { info.family.forEach { put(it) } })
            put("x", JSONArray().apply { info.confusions.forEach { put(it) } })
            put("n", JSONArray().apply { info.answers.forEach { put(it) } })
            put(
                "c",
                JSONArray().apply {
                    info.collocations.forEach { group ->
                        put(
                            JSONObject()
                                .put("g", group.pattern)
                                .put("w", JSONArray().apply { group.words.forEach { put(it) } }),
                        )
                    }
                },
            )
        }
        val key = WordStoreKey.of(info.word)
        val card = VocabWord(
            word = info.word,
            meaning = info.meaning,
            definition = info.definition,
            reading = info.reading,
            examples = info.examples,
            related = info.related,
            synonyms = info.synonyms,
            antonyms = info.antonyms,
            root = info.root,
            family = info.family,
            confusions = info.confusions,
            collocations = info.collocations,
            answers = info.answers,
            language = info.language,
        )
        synchronized(lock) {
            prefs.edit().putString(key, json.toString()).apply()
            missing.removeAll { it.startsWith("$key|") }
            cache[key] = card
        }
    }

    /**
     * Kelime düzeltilince eski yazımın bilgisi ortada kalmasın.
     *
     * Eski anahtarda bilgi kalmış olabilir; yeni anahtara boş değer
     * yazılıyor ki get oraya düşüp silinen bilgiyi geri getirmesin. Eski
     * anahtar yalnız bu kartınsa o da siliniyor; başka kartla ortak
     * olabiliyorsa («DIŞ» → «diş») dokunulmuyor.
     */
    fun forget(word: String) {
        val key = WordStoreKey.of(word)
        synchronized(lock) {
            val edit = prefs.edit()
            if (word.lowercase() != key) edit.putString(key, "") else edit.remove(key)
            WordStoreKey.legacy(word)?.let { edit.remove(it) }
            edit.apply()
            cache.remove(key)
            missing.removeAll { it.startsWith("$key|") }
        }
    }

    private fun JSONArray?.toCollocations(): List<Collocation> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { index ->
            val group = optJSONObject(index) ?: return@mapNotNull null
            val pattern = group.optString("g").trim()
            val words = group.optJSONArray("w").toList()
            if (pattern.isBlank() || words.isEmpty()) null else Collocation(pattern, words)
        }
    }

    private fun JSONArray?.toList(): List<String> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { optString(it).takeIf { s -> s.isNotBlank() } }
    }

    private companion object {
        const val PREFS_NAME = "merkez_kelime_ai"
    }
}

/** Anlam bütünüyle Arap harfleriyle mi yazılmış; tek bir Latin harfi bile onu elle yazılmış sayıyor. */
internal fun isForeignMeaning(meaning: String): Boolean =
    meaning.any { it in '\u0600'..'\u06FF' } &&
        meaning.none { it.isLetter() && it < '\u0250' }
