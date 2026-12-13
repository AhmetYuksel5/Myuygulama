package com.ahmety.uygulama.feature.vocab

import com.ahmety.uygulama.core.database.dao.VocabDao
import com.ahmety.uygulama.core.database.entity.ChangeEntityType
import com.ahmety.uygulama.core.database.entity.ChangeOperation
import com.ahmety.uygulama.core.database.entity.VocabProgressEntity
import com.ahmety.uygulama.core.database.repository.EntryRepository
import com.ahmety.uygulama.core.database.repository.VocabProgressRepository
import com.ahmety.uygulama.core.database.sync.ChangeRecorder
import com.ahmety.uygulama.core.database.sync.Now
import com.ahmety.uygulama.core.designsystem.highlightKey
import com.ahmety.uygulama.core.designsystem.sameCardKey
import com.ahmety.uygulama.core.model.EntryType
import com.ahmety.uygulama.core.model.HighlightColor
import com.ahmety.uygulama.core.model.HighlightRef
import com.ahmety.uygulama.core.model.VocabSource
import com.ahmety.uygulama.core.model.VocabDecision
import com.ahmety.uygulama.core.model.VocabSchedule
import com.ahmety.uygulama.core.model.VocabStatus
import com.ahmety.uygulama.core.model.nextSchedule
import com.ahmety.uygulama.core.model.startOfDay
import com.ahmety.uygulama.core.model.VocabWord
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Kelime listesi tamamen kendi okuduğun ve izlediğinden geliyor: kitapta
 * **mavi** işaretlediğin kelimeler, **kırmızı** işaretlediğin cümleler, film
 * altyazısından çıkarılanlar ve başka uygulamalarda seçip gönderdiklerin.
 * Hazır bir deste yok — bilmediğin kelime zaten senin karşına çıkan kelime.
 *
 * Kararlar ve tekrar programı veritabanında; yazmalar değişiklik
 * günlüğünden geçtiği için ikinci telefona da taşınıyor.
 */
@Singleton
class VocabRepository @Inject constructor(
    private val vocabDao: VocabDao,
    private val entryRepository: EntryRepository,
    private val enrichment: WordEnrichmentStore,
    private val changeRecorder: ChangeRecorder,
    private val progressStore: VocabProgressRepository,
    private val json: Json,
    private val now: Now,
) {

    /**
     * Kitapta/altyazıda **mavi** işaretlenmiş kelimeler. Akış olarak veriyoruz:
     * yeni bir kelime işaretleyince uygulamayı yeniden başlatmadan destede
     * belirmesi gerekiyor.
     *
     * Kaynağın adı (kitabın/filmin başlığı) da geliyor: kelime listesini
     * "şu kitaptan" ya da "şu filmden" diye süzebilmek için.
     */
    fun observeBookWords(): Flow<List<VocabWord>> = combine(
        entryRepository.observeByType(EntryType.HIGHLIGHT),
        entryRepository.observeByType(EntryType.DOCUMENT),
        // Pocket'taki sayfalar ayrı bir kayıt türü ama onlarda da kelime
        // işaretleniyor; başlıkları olmadan kelimeler "kaynağı yok"
        // bölmesine düşerdi.
        entryRepository.observeByType(EntryType.ARTICLE),
    ) { entries, documents, articles ->
        val titleById = (documents + articles).associate { it.id to it.title.trim() }
        // Hangi kayıt film: kelimenin "Kitaptan" mı "Filmden" mi geldiği
        // buradan belirleniyor, işaretin üzerindeki etiketten değil.
        val filmIds = documents
            .filter { HighlightRef.isFilmDocument(it.source) }
            .map { it.id }
            .toSet()
        entries
            // Mavi = bilmediğin kelime, kırmızı = anlamadığın cümle/cümlecik.
            // İkisi de çalışılacak; kartta farklı davranıyorlar.
            .filter { HighlightRef.color(it.source) in STUDIED_COLORS }
            .filter { it.title.isNotBlank() }
            .let { studied ->
                // Kart listesi elde: eski (lowercase) bilgi anahtarını başka
                // kartla paylaşmayan I'lı kelimenin bilgisi de yeni anahtara taşınabiliyor.
                val shared = WordStoreKey.sharedLegacy(studied.map { it.title.trim() })
                studied.map { it to (WordStoreKey.of(it.title) in shared) }
            }
            .map { (entry, legacyShared) ->
                val word = entry.title.trim()
                // Daha önce yapay zekâyla doldurulduysa onu kullan.
                val filled = enrichment.get(word, legacyShared)
                val kind = HighlightRef.kind(entry.source)
                val documentId = HighlightRef.sourceId(entry.source)
                val passage = HighlightRef.color(entry.source) == HighlightColor.RED
                VocabWord(
                    word = word,
                    meaning = filled?.meaning.orEmpty(),
                    definition = filled?.definition.orEmpty(),
                    reading = filled?.reading.orEmpty(),
                    examples = filled?.examples.orEmpty(),
                    related = filled?.related.orEmpty(),
                    synonyms = filled?.synonyms.orEmpty(),
                    antonyms = filled?.antonyms.orEmpty(),
                    root = filled?.root.orEmpty(),
                    family = filled?.family.orEmpty(),
                    confusions = filled?.confusions.orEmpty(),
                    collocations = filled?.collocations.orEmpty(),
                    answers = filled?.answers.orEmpty(),
                    language = filled?.language.orEmpty(),
                    context = entry.body.trim(),
                    // Kaynağın türünü işaretin etiketinden değil, gösterdiği
                    // kayıttan okuyoruz. Filmi kitaplıkta okurken elle
                    // işaretlenen kelimeler bir dönem "book" etiketiyle
                    // kaydedilmişti; etikete güvenilirse o kelimeler
                    // "Kitaptan" görünüyor ve iki kaynak birbirine karışıyor.
                    // Kayıt hâlâ filmi gösterdiği için doğrusu buradan çıkıyor
                    // ve eski işaretler de kendiliğinden düzeliyor.
                    source = when {
                        kind == HighlightRef.KIND_SELECTION -> VocabSource.SELECTION
                        kind == HighlightRef.KIND_LIST -> VocabSource.LIST
                        kind == HighlightRef.KIND_MANUAL -> VocabSource.MANUAL
                        kind == HighlightRef.KIND_ARTICLE -> VocabSource.ARTICLE
                        documentId != null && documentId in filmIds -> VocabSource.SUBTITLE
                        kind == HighlightRef.KIND_SUBTITLE -> VocabSource.SUBTITLE
                        else -> VocabSource.BOOK
                    },
                    sourceName = documentId?.let { titleById[it] }.orEmpty(),
                    isPassage = passage,
                )
            }
            // Türkçe ı/i ayrı: "dış" ile "diş" iki kart (lowercase ikisini birleştiriyordu).
            .distinctBy { highlightKey(it.word) }
    }

    /**
     * Kelimeyi kökünden siler: kitaptaki/filmdeki işaret de kalkıyor.
     *
     * Eskiden yalnızca listeden gizliyorduk; kitabı açınca kelime hâlâ
     * boyalı duruyordu. Artık işaretleme kaydının kendisi siliniyor.
     *
     * Yalnızca çalışılan renkler siliniyor: sarı ya da yeşil işaretlediğin
     * bir yer kelime listesine hiç düşmüyor, dolayısıyla buradan silinmesi
     * de gerekmiyor. Kayıt aynı metnin başka geçişlerinde sarı/yeşil yer
     * taşıyabiliyor; kayıt bütünüyle silinince onlar da gidiyordu, artık
     * yalnız mavi/kırmızı yerler kalkıyor ([removeStudied]).
     *
     * Tekrar programındaki satır da temizleniyor. Olmasaydı kelimeyi
     * yeniden işaretlediğinde eski "öğrendim" damgasıyla geri gelir ve
     * destede hiç görünmezdi.
     */
    suspend fun deleteWord(word: VocabWord) {
        val target = word.word.trim()
        entryRepository.listByType(EntryType.HIGHLIGHT)
            .filter { sameCardKey(it.title, target) }
            .filter { HighlightRef.color(it.source) in STUDIED_COLORS }
            .forEach { removeStudied(it.id, it.source) }
        // Kartın bilgisi de gidiyor: kalsaydı «diş» silinince bilgisi «DIŞ»
        // kartının eski anahtarıyla çakışıp ona taşınabiliyordu.
        enrichment.forget(target)
        forgetProgress(target)
    }

    /**
     * Elle yazılan kelimeyi ekler.
     *
     * Kaynağı yok: bir kitaptan ya da filmden gelmiyor, aklına geldiği için
     * ekleniyor. Zaten listendeyse ikinci kayıt açılmıyor — kelime listesi
     * aynı yazımı tek satır gösterdiği için görünmeyen bir artık kalırdı.
     *
     * Geriye eklenip eklenmediği dönüyor.
     */
    suspend fun addWord(text: String, color: HighlightColor): Boolean {
        val target = text.trim()
        if (target.isBlank()) return false

        val already = entryRepository.listByType(EntryType.HIGHLIGHT)
            .any { sameCardKey(it.title, target) }
        if (already) return false

        entryRepository.createEntry(
            type = EntryType.HIGHLIGHT,
            title = target,
            body = "",
            source = HighlightRef.encode(
                kind = HighlightRef.KIND_MANUAL,
                sourceId = 0L,
                color = color,
            ),
        )
        return true
    }

    /**
     * Verilen kelimelerin hepsini birden siler.
     *
     * Tek tek silmek yüz kelimede yüz onay demek. İşaretleme kayıtları tek
     * geçişte taranıyor: kelime başına ayrı bir sorgu, listenin uzunluğuyla
     * çarpılınca gözle görülür bir bekleme oluyordu.
     *
     * Geriye gerçekten kaç kelimenin silindiği dönüyor.
     */
    suspend fun deleteWords(words: Collection<VocabWord>): Int {
        val targets = words.map { it.word.trim() }
            .filter { it.isNotBlank() }
            .map { highlightKey(it) }
            .toSet()
        if (targets.isEmpty()) return 0

        entryRepository.listByType(EntryType.HIGHLIGHT)
            .filter { highlightKey(it.title) in targets }
            .filter { HighlightRef.color(it.source) in STUDIED_COLORS }
            .forEach { removeStudied(it.id, it.source) }

        words.forEach { enrichment.forget(it.word.trim()) }
        progressStore.forgetAll(words.map { it.word.trim() })
        return targets.size
    }

    /**
     * Kelimenin ya da cümlenin kendisini düzeltir.
     *
     * Kitaptan gelen metin bazen bozuk oluyor ("shittyjobs"), bazen yanlış
     * yeri seçmiş oluyorsun. Düzeltme işaretleme kaydının başlığına yazılıyor,
     * yani kitapta da düzeliyor. Eski yazımın bilgisi ve tekrar geçmişi
     * siliniyor: artık başka bir kelime.
     */
    suspend fun renameWord(old: VocabWord, newText: String): Boolean {
        val target = newText.trim()
        val previous = old.word.trim()
        // Aynı kart anahtarı ("paris" → "Paris") değişiklik sayılmıyor; eskiden
        // ignoreCase "dış" → "diş" düzeltmesini de değişiklik yok sayıyordu.
        if (target.isBlank() || sameCardKey(target, previous)) return false

        entryRepository.listByType(EntryType.HIGHLIGHT)
            .filter { sameCardKey(it.title, previous) }
            .filter { HighlightRef.color(it.source) in STUDIED_COLORS }
            .forEach { entry ->
                // Düzeltme yalnız kartın (mavi/kırmızı) işaretlerine: aynı
                // kayıttaki sarı/yeşil yerler kitaptaki eski yazımın işaretleri,
                // onlar eski başlıkla kalıyor. Eskiden kaydın bütünü yeni
                // başlığa geçiyordu.
                val split = splitStudied(entry.source)
                if (split == null) {
                    entryRepository.updateEntry(entry.id, target, entry.body)
                } else {
                    entryRepository.updateSource(entry.id, split.rest)
                    entryRepository.createEntry(EntryType.HIGHLIGHT, target, entry.body, split.studied)
                }
            }

        enrichment.forget(previous)
        forgetProgress(previous)
        return true
    }

    /**
     * İşaretin rengini değiştirir: mavi kelime, kırmızı cümle.
     *
     * Çalışırken fark ediyorsun — "bu aslında bir kelime değil, çözemediğim
     * bir cümleymiş". Kitaba dönüp işareti bulmak gerekmesin diye karttan da
     * yapılabiliyor. Bilgisi siliniyor çünkü kelime ve cümle için yapay
     * zekâya giden yönerge başka; eldeki bilgi yanlış kalıptan.
     */
    suspend fun setPassage(word: VocabWord, passage: Boolean) {
        if (word.isPassage == passage) return
        val target = word.word.trim()
        val color = if (passage) HighlightColor.RED else HighlightColor.BLUE
        entryRepository.listByType(EntryType.HIGHLIGHT)
            .filter { sameCardKey(it.title, target) }
            .filter { HighlightRef.color(it.source) in STUDIED_COLORS }
            .forEach { entry ->
                // Yalnız kalem değişiyor; kayıtlı yerler, yer renkleri ve PDF
                // sayfa işaretleri kalıyor. Eskiden kaynak baştan yazılıyordu:
                // yerler düşüyor, kitaptaki işaret kelimenin her geçişine
                // yayılıyordu.
                val source = entry.source ?: return@forEach
                val next = HighlightRef.withPen(source, color)
                if (next != source) entryRepository.updateSource(entry.id, next)
            }
        enrichment.forget(target)
    }

    /**
     * Kaydın mavi/kırmızı yerlerini ve sayfa işaretlerini kaldırır; başka
     * renkte işaret kalırsa kayıt onlarla sürüyor, kalmazsa siliniyor.
     */
    private suspend fun removeStudied(id: Long, source: String?) {
        val rest = HighlightRef.sourceWithoutColors(source, STUDIED_COLORS)
        when {
            rest == null -> entryRepository.deleteEntry(id)
            rest != source -> entryRepository.updateSource(id, rest)
        }
    }

    /** Tekrar programındaki satırı siler; senkronda karşı tarafa da geçiyor. */
    private suspend fun forgetProgress(word: String) = progressStore.forget(word)

    /** Kullanıcının elle düzenlediği ya da çoğalttığı kelime bilgisi. */
    fun saveEdit(word: VocabWord) {
        enrichment.put(
            com.ahmety.uygulama.core.ai.WordInfo(
                word = word.word,
                meaning = word.meaning,
                definition = word.definition,
                reading = word.reading,
                examples = word.examples,
                related = word.related,
                synonyms = word.synonyms,
                antonyms = word.antonyms,
                root = word.root,
                family = word.family,
                confusions = word.confusions,
                collocations = word.collocations,
                answers = word.answers,
                language = word.language,
            ),
        )
    }

    /**
     * Yapay zekâdan gelen bilgiyi yazar.
     *
     * Kart üstünde sorup kaydettiğin yanıtlar korunuyor: onlar senin
     * notların, modelin ürettiği bilginin yenilenmesiyle silinmemeliler.
     */
    fun saveEnrichment(info: com.ahmety.uygulama.core.ai.WordInfo) {
        val kept = enrichment.get(info.word)?.answers.orEmpty()
        enrichment.put(if (kept.isEmpty()) info else info.copy(answers = kept))
    }

    /** Kart üstünde sorulan soruyu ve yanıtını kelimeye ekler. */
    fun saveAnswer(word: VocabWord, note: String) {
        val current = enrichment.get(word.word) ?: word
        saveEdit(current.copy(word = word.word, answers = current.answers + note))
    }

    /**
     * Akıştan gelen kitap kelimelerine, varsa yapay zekâ ile doldurulmuş
     * bilgileri uygular. Akış veritabanından geldiği için zenginleştirme
     * yazıldığında kendiliğinden güncellenmiyor.
     */
    fun applyEnrichment(words: List<VocabWord>): List<VocabWord> = words.map { word ->
        // Liste bir süzgecin parçası olabilir; eski anahtarın paylaşıldığı
        // buradan anlaşılmıyor, taşıma kart listesini gören observeBookWords'te.
        val filled = enrichment.get(word.word) ?: return@map word
        word.copy(
            meaning = filled.meaning,
            definition = filled.definition,
            reading = filled.reading,
            examples = filled.examples,
            related = filled.related,
            synonyms = filled.synonyms,
            antonyms = filled.antonyms,
            root = filled.root,
            family = filled.family,
            confusions = filled.confusions,
            collocations = filled.collocations,
            answers = filled.answers,
            language = filled.language,
        )
    }

    fun observeProgress(): Flow<List<VocabProgressEntity>> = vocabDao.observeAll()

    fun observeCount(status: VocabStatus): Flow<Int> =
        vocabDao.observeCountByStatus(status.name)

    /**
     * Karara göre kelimeyi programda ilerletir.
     *
     * Zamanlamanın kendisi [nextSchedule] içinde, saf bir fonksiyonda; burada
     * yalnızca satırı okuyup yazıyoruz. [revealed] kartın anlamının açılıp
     * açılmadığı: açtıysan hatırlayamadın, kademe ilerlemiyor.
     */
    suspend fun applyDecision(word: String, decision: VocabDecision, revealed: Boolean): VocabSchedule {
        val timestamp = now.millis()
        val existing = vocabDao.get(word)
        val next = nextSchedule(
            current = existing?.toSchedule() ?: VocabSchedule(word = word),
            decision = decision,
            now = timestamp,
            revealed = revealed,
            dayStart = startOfDay(timestamp, zoneOffsetMillis(timestamp)),
        )
        val entity = VocabProgressEntity(
            word = word,
            status = next.status.name,
            updatedAt = timestamp,
            box = next.box,
            dueAt = next.dueAt,
            lastReviewedAt = next.lastReviewedAt,
            introducedAt = next.introducedAt,
            reviewCount = next.reviewCount,
            lapseCount = next.lapseCount,
            postponeCount = next.postponeCount,
            revealCount = next.revealCount,
            stability = next.stability,
            difficulty = next.difficulty,
        )
        vocabDao.upsert(entity)
        changeRecorder.record(
            entityType = ChangeEntityType.VOCAB,
            entityUuid = word,
            operation = ChangeOperation.UPSERT,
            payload = json.encodeToString(VocabProgressEntity.serializer(), entity),
        )
        return next
    }

    /**
     * Kelimenin şu anki tekrar satırı; karar geri alınabilsin diye önceden
     * okunuyor. Silinmiş (damgalı) satır "satır yok" sayılıyor: yoksa geri
     * almak, kelimenin çoktan silinmiş eski kademesini diriltiyordu.
     */
    suspend fun progressOf(word: String): VocabProgressEntity? =
        vocabDao.get(word)?.takeIf { it.deletedAt == null }

    /**
     * Bir kararı geri alır: tekrar satırını karardan önceki hâline döndürür.
     *
     * Önceden satır yoksa (kelimeye ilk kez karar verilmişti) satır siliniyor;
     * kelime yeniden "Yeni" sayılıyor. Yazma değişiklik günlüğünden geçiyor,
     * yoksa ikinci telefon geri alınmış kararı görmeye devam ederdi. Zaman
     * damgası yenileniyor ki eşitlemede eski karar bu satırı ezmesin.
     */
    suspend fun restoreProgress(word: String, previous: VocabProgressEntity?) {
        if (previous == null) {
            forgetProgress(word)
            return
        }
        val restored = previous.copy(updatedAt = now.millis(), deletedAt = null)
        vocabDao.upsert(restored)
        changeRecorder.record(
            entityType = ChangeEntityType.VOCAB,
            entityUuid = word,
            operation = ChangeOperation.UPSERT,
            payload = json.encodeToString(VocabProgressEntity.serializer(), restored),
        )
    }

    /** Cihazın UTC farkı; gün sınırı yerel saatle hesaplansın diye. */
    fun zoneOffsetMillis(at: Long): Long =
        java.util.TimeZone.getDefault().getOffset(at).toLong()

    fun nowMillis(): Long = now.millis()

    private companion object {
        /** Kelime destesine düşen işaretleme renkleri. */
        val STUDIED_COLORS = HighlightRef.STUDIED_COLORS
    }
}

/** Bir kaydın kart (mavi/kırmızı) kısmı ile geri kalanı. */
internal data class StudiedSplit(val studied: String, val rest: String)

/**
 * Kayıt hem çalışılan hem başka renkte işaret taşıyorsa ikiye ayırır; hepsi
 * çalışılan renkteyse (ya da kaynak yoksa) null: kayıt olduğu gibi kalır.
 */
internal fun splitStudied(source: String?): StudiedSplit? {
    if (source == null) return null
    val rest = HighlightRef.sourceWithoutColors(source, HighlightRef.STUDIED_COLORS) ?: return null
    val others = HighlightColor.values().toSet() - HighlightRef.STUDIED_COLORS
    val studied = HighlightRef.sourceWithoutColors(source, others) ?: return null
    if (rest == source || studied == source) return null
    return StudiedSplit(studied, rest)
}

/** Veritabanı satırını zamanlama mantığının anladığı saf hâle çevirir. */
fun VocabProgressEntity.toSchedule(): VocabSchedule = VocabSchedule(
    word = word,
    status = runCatching { VocabStatus.valueOf(status) }.getOrDefault(VocabStatus.NEW).normalized(),
    box = box,
    dueAt = dueAt,
    lastReviewedAt = lastReviewedAt,
    introducedAt = introducedAt,
    reviewCount = reviewCount,
    lapseCount = lapseCount,
    postponeCount = postponeCount,
    revealCount = revealCount,
    stability = stability,
    difficulty = difficulty,
)
