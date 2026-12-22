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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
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
    private val images: WordImageStore,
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
        // Kart bilgisi JSON'dan çözülüyor; uzun listede bu iş ana iş parçacığını durduruyordu.
        .flowOn(Dispatchers.Default)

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
        // Görsel de: kalsaydı kelime yeniden işaretlenince eski resmiyle geliyordu.
        withContext(Dispatchers.IO) { images.delete(target) }
        forgetProgress(listOf(target))
    }

    /**
     * Elle yazılan kelimeyi ekler.
     *
     * Kaynağı yok: bir kitaptan ya da filmden gelmiyor, aklına geldiği için
     * ekleniyor. Zaten listendeyse ikinci kayıt açılmıyor — kelime listesi
     * aynı yazımı tek satır gösterdiği için görünmeyen bir artık kalırdı.
     * Yalnız sarı ya da yeşil işaretli metin listede değil; engel sayılmıyor.
     *
     * Geriye eklenip eklenmediği dönüyor.
     */
    suspend fun addWord(text: String, color: HighlightColor): Boolean {
        val target = text.trim()
        if (target.isBlank()) return false

        val already = entryRepository.listByType(EntryType.HIGHLIGHT)
            .any { isStudied(it.source) && sameCardKey(it.title, target) }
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
        withContext(Dispatchers.IO) { words.forEach { images.delete(it.word.trim()) } }
        forgetProgress(words.map { it.word })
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
        withContext(Dispatchers.IO) { images.delete(previous) }
        forgetProgress(listOf(previous))
        return true
    }

    /**
     * Yalnız büyük/küçük harfi düzeltir ("paris" → "Paris"). Aynı kart: bilgisi, görseli ve
     * tekrar geçmişi yerinde kalıyor. Kaydın sarı/yeşil yerleri ayrılmıyor; ayrılsaydı
     * kitapta aynı anahtarlı iki kayıt olur, işaret kutusu hangisine bakacağını bilemezdi.
     */
    suspend fun recaseWord(old: VocabWord, newText: String) {
        val target = newText.trim()
        val previous = old.word.trim()
        if (target == previous || !sameCardKey(target, previous)) return
        entryRepository.listByType(EntryType.HIGHLIGHT)
            .filter { isStudied(it.source) && sameCardKey(it.title, previous) }
            .forEach { entryRepository.updateEntry(it.id, target, it.body) }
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
        // Karta kaydettiğin yanıtlar senin notların; yalnız modelin yazdığı bilgi gidiyor.
        val notes = enrichment.get(target)?.answers.orEmpty()
        enrichment.forget(target)
        if (notes.isNotEmpty()) saveEdit(VocabWord(word = target, meaning = "", answers = notes))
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

    /** İşaretin rengi kelime listesine düşen renklerden mi. */
    private fun isStudied(source: String?): Boolean = HighlightRef.color(source) in STUDIED_COLORS

    /**
     * Kartların tekrar satırlarını siler; senkronda karşı tarafa da geçiyor. Kartın başka
     * yazımla kalmış satırı da gidiyor, yoksa kelime yeniden eklenince o satır geri geliyordu.
     */
    private suspend fun forgetProgress(words: Collection<String>) {
        val keys = words.map { highlightKey(it) }.toSet()
        val rows = vocabDao.observeAll().first()
        val same = withContext(Dispatchers.Default) { rows.map { it.word }.filter { highlightKey(it) in keys } }
        progressStore.forgetAll(same)
    }

    /**
     * Kartın tekrar satırı. Satır kelimenin yazımıyla kayıtlı, kart ise [highlightKey] ile
     * birleşiyor: başka kitapta "However" diye işaretlenince "however" satırı bulunmuyor,
     * öğrenilmiş kelime sıfırdan başlıyordu.
     */
    private suspend fun progressRow(word: String): VocabProgressEntity? {
        val key = highlightKey(word)
        val rows = vocabDao.observeAll().first()
        return withContext(Dispatchers.Default) {
            rows.filter { highlightKey(it.word) == key }.maxWithOrNull(PROGRESS_ORDER)
        }
    }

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
        // Gelen bilgide de yeni bir yanıt olabiliyor (başka uygulamada sorulan ikinci soru).
        enrichment.put(info.copy(answers = (kept + info.answers).distinct()))
    }

    /**
     * Kartın bilgisi istek sürerken elle yazıldıysa yalnız boş alanları doldurur; yazdığın
     * anlam, geç gelen yanıtla silinmesin.
     */
    fun saveMissing(info: com.ahmety.uygulama.core.ai.WordInfo) {
        val current = enrichment.get(info.word)
        if (current == null || (current.meaning.isBlank() && current.definition.isBlank())) {
            saveEnrichment(info)
        } else {
            saveEdit(fillBlanks(current, info))
        }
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

    /** Kartın kayıtlı bilgisi şu anki hâliyle; ekrandaki kopya istek sürerken eskimiş olabilir. */
    fun stored(word: VocabWord): VocabWord = applyEnrichment(listOf(word)).single()

    fun observeProgress(): Flow<List<VocabProgressEntity>> = vocabDao.observeAll()

    /**
     * Karara göre kelimeyi programda ilerletir.
     *
     * Zamanlamanın kendisi [nextSchedule] içinde, saf bir fonksiyonda; burada
     * yalnızca satırı okuyup yazıyoruz. [revealed] kartın anlamının açılıp
     * açılmadığı: açtıysan hatırlayamadın, kademe ilerlemiyor.
     */
    suspend fun applyDecision(word: String, decision: VocabDecision, revealed: Boolean): VocabSchedule {
        val timestamp = now.millis()
        val existing = progressRow(word)
        // Satırın kendi yazımı korunuyor: senkronda kimlik o, iki telefon ayrı satır açmasın.
        val rowWord = existing?.word ?: word
        val current = existing?.toSchedule() ?: VocabSchedule(word = word)
        val next = nextSchedule(
            current = current,
            decision = decision,
            now = timestamp,
            revealed = revealed,
            dayStart = startOfDay(timestamp, zoneOffsetMillis(timestamp)),
        )
        // Yalnız sıradaki karta geçildi; yazacak bir şey yok.
        if (existing != null && next == current) return next
        val entity = VocabProgressEntity(
            word = rowWord,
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
            entityUuid = rowWord,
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
    suspend fun progressOf(word: String): VocabProgressEntity? = progressRow(word)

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
            forgetProgress(listOf(word))
            return
        }
        val restored = previous.copy(updatedAt = now.millis(), deletedAt = null)
        vocabDao.upsert(restored)
        changeRecorder.record(
            entityType = ChangeEntityType.VOCAB,
            entityUuid = restored.word,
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

/**
 * Aynı kartın iki satırı varsa hangisi geçerli: önce karar taşıyan, sonra en son yazılan.
 * Yalnız "sonra" denmiş boş satır, öğrenilmiş satırın önüne geçmesin.
 */
internal val PROGRESS_ORDER: Comparator<VocabProgressEntity> = compareBy(
    { it.lastReviewedAt != null || it.status == VocabStatus.KNOWN.name || it.status == VocabStatus.IGNORED.name },
    { it.updatedAt },
)

/** Tekrar satırları kart anahtarıyla; aynı kartın satırlarından [PROGRESS_ORDER]'a göre biri. */
internal fun schedulesByCard(rows: List<VocabProgressEntity>): Map<String, VocabSchedule> =
    rows.groupBy { highlightKey(it.word) }
        .mapValues { (_, same) -> same.maxWith(PROGRESS_ORDER).toSchedule() }

/** [card]'ın dolu alanlarına dokunmadan boşlarını [info]'dan tamamlar. */
internal fun fillBlanks(card: VocabWord, info: com.ahmety.uygulama.core.ai.WordInfo): VocabWord = card.copy(
    meaning = card.meaning.ifBlank { info.meaning },
    definition = card.definition.ifBlank { info.definition },
    reading = card.reading.ifBlank { info.reading },
    examples = card.examples.ifEmpty { info.examples },
    related = card.related.ifEmpty { info.related },
    synonyms = card.synonyms.ifEmpty { info.synonyms },
    antonyms = card.antonyms.ifEmpty { info.antonyms },
    root = card.root.ifBlank { info.root },
    family = card.family.ifEmpty { info.family },
    confusions = card.confusions.ifEmpty { info.confusions },
    collocations = card.collocations.ifEmpty { info.collocations },
    language = card.language.ifBlank { info.language },
)

/**
 * Düzenleme penceresinin sonucunu kartın şu anki hâline uygular: yalnız pencerede
 * değişen alanlar geçiyor. Pencere açıkken gelen anlam ve örnekler, açılıştaki boş
 * alanlarla ezilmesin. Bilerek boşaltılan alan da değişiklik sayılıyor.
 */
internal fun mergeEdit(current: VocabWord, original: VocabWord, edited: VocabWord): VocabWord {
    fun <T> pick(field: (VocabWord) -> T): T =
        if (field(edited) != field(original)) field(edited) else field(current)
    return current.copy(
        word = edited.word,
        meaning = pick { it.meaning },
        definition = pick { it.definition },
        examples = pick { it.examples },
        synonyms = pick { it.synonyms },
        antonyms = pick { it.antonyms },
        root = pick { it.root },
        family = pick { it.family },
        confusions = pick { it.confusions },
        collocations = pick { it.collocations },
    )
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
