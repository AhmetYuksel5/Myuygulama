package com.ahmety.uygulama.core.ai

import com.ahmety.uygulama.core.model.Collocation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Bir kelime için üretilen sözlük bilgisi. */
data class WordInfo(
    val word: String,
    val meaning: String,
    val definition: String,
    /** Arapçada harekeli yazım, okunuş ve ezberlenecek biçimler. */
    val reading: String = "",
    val examples: List<String>,
    val related: List<String>,
    val synonyms: List<String>,
    val antonyms: List<String>,
    /** Kelimenin kökeni: "morph- (Yun. morphē = şekil)". */
    val root: String,
    val family: List<String>,
    val confusions: List<String>,
    /**
     * Kelimenin hangi kelimelerle birlikte kullanıldığı, dilbilgisi kalıbına
     * göre gruplanmış — Oxford Collocations Dictionary mantığı.
     */
    val collocations: List<Collocation>,
    /** Kullanıcının kart üstünde sorup kaydettiği sorular ve yanıtları. */
    val answers: List<String> = emptyList(),
    /** Kelimenin dili (ISO kodu); model söylüyor. */
    val language: String = "",
)

sealed interface AiResult<out T> {
    data class Ok<T>(val value: T) : AiResult<T>
    data class Failed(val reason: String) : AiResult<Nothing>
}

/**
 * OpenAI ile konuşan ince katman.
 *
 * Anahtar yalnızca istek başlığında kullanılıyor; hiçbir yere yazılmıyor ve
 * hata mesajlarına konmuyor.
 */
@Singleton
class OpenAiClient @Inject constructor(
    private val settings: AiSettings,
) {

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Kelimenin Türkçe karşılığını, kısa İngilizce tanımını, üç örneğini ve
     * ilgili kelimelerini üretir. [context] verilirse (kitapta geçtiği cümle)
     * anlam o bağlama göre seçilir — bir kelimenin birden çok anlamı olabiliyor.
     */
    suspend fun describeWord(
        word: String,
        context: String = "",
        passage: Boolean = false,
        sourceName: String = "",
        brief: String = "",
    ): AiResult<WordInfo> {
        // "word" tek kelime de olabilir, kitaptan seçilmiş bir öbek de.
        settings.missingWordKey()?.let { return AiResult.Failed(it) }

        // Dili kelimenin kendisinden anlıyoruz: Arap harfi varsa Arapça
        // yönergesi. Böylece iki dil aynı destede yan yana durabiliyor ve
        // kayıtlara bir "dil" alanı eklemek gerekmiyor.
        val arabic = word.any { it in '\u0600'..'\u06FF' }
        val instruction = when {
            passage -> passageInstruction(arabic)
            arabic -> arabicWordInstruction()
            else -> wordInstruction()
        } + CARD_TAIL + levelInstruction()
        // Kitabın ya da filmin adı da gidiyor: aynı cümle bir mafya filminde
        // ve bir iş kitabında farklı şey demek olabiliyor, argo ve göndermeler
        // ancak eseri bilerek çözülüyor.
        val userText = buildString {
            append("Input: ").append(word)
            if (sourceName.isNotBlank()) {
                append("\nIt is from this book or film: ").append(sourceName)
            }
            // Eserin künyesi: dönem, kişiler, dilin düzeyi. Metnin tamamını
            // göndermenin ucuz ve kalıcı karşılığı.
            if (brief.isNotBlank()) {
                append("\nBackground on that work, for YOUR disambiguation only — ")
                append("never write about it, never mention the genre: ")
                append(brief)
            }
            if (context.isNotBlank()) {
                append("\nIt appeared in this passage, so prefer the reading that fits it:\n")
                append(context)
            }
        }

        // Anlam Türkçe değil de Arap harfiyle (Farsça) gelirse bir kez daha
        // isteniyor (kullanıcı 2026-12-10: "bir daha böyle bir şey olmasın").
        repeat(2) { attempt ->
            val text = if (attempt == 0) userText else "$userText\n$TURKISH_REMINDER"
            val parsed = when (val result = complete(instruction, text, json = true, temperature = 0.3)) {
                is AiResult.Failed -> return result
                is AiResult.Ok -> runCatching { parseWord(word, JSONObject(jsonPart(result.value))) }
                    .getOrElse { AiResult.Failed("Yanıt anlaşılamadı.") }
            }
            if (parsed !is AiResult.Ok) return parsed
            val info = parsed.value
            if (!info.meaning.hasArabicScript()) {
                return AiResult.Ok(if (arabic) info.copy(language = "ar") else info)
            }
        }
        return AiResult.Failed("Anlam Türkçe gelmedi; yeniden dene.")
    }

    /**
     * Kelimenin bir satırlık karşılığı.
     *
     * [describeWord] ile aynı şey değil: o kartın tamamını üretiyor ve
     * saniyeler sürüyor. Burada amaç işaretlemeden önceki o kısa bakış —
     * "bunu zaten biliyor muyum?".
     *
     * Uygulamanın en çok okunan yazısı bu; kartla aynı modeli kullanıyor.
     */
    suspend fun glossWord(
        word: String,
        context: String = "",
        sourceName: String = "",
        brief: String = "",
    ): AiResult<String> {
        settings.missingWordKey()?.let { return AiResult.Failed(it) }
        if (word.isBlank()) return AiResult.Failed("Kelime boş.")

        val instruction = buildString {
            append("You are a literary translator working into Turkish for a ")
            append("reader who is in the middle of a book or film in a foreign ")
            append("language (usually English, sometimes German, French or another). ")
            append("Write the Turkish a good translator would write — natural, ")
            append("idiomatic Turkish that reads as if it had been written in ")
            append("Turkish — never a word-for-word rendering. ")
            // Bağlam penceresi genişledi (seçimin on beş kelime öncesi ve
            // sonrası). Genişleyince "hangisini çevireceğim" sorusu
            // ortaya çıkıyor: cevabı her zaman Input.
            append("Translate ONLY the text given as Input. The passage is ")
            append("there so you can choose the right sense of an ambiguous ")
            append("word; never translate the passage, never extend the ")
            append("translation beyond the Input, and never trim it either — ")
            append("what comes back must correspond exactly to the Input. ")
            // Tek kelimede karşılık, öbekte çeviri isteniyor: ikisine tek
            // bir uzunluk vermek yanlıştı. Kısa tutmayı emretmek uzun bir
            // seçimde özete dönüyordu — cümlenin yarısı kayboluyordu.
            append("A single word gets its Turkish equivalent(s) for THIS ")
            append("passage, in a few words. ")
            append("Anything longer gets a COMPLETE translation: every clause, ")
            append("nothing summarised, nothing left out. It may be as long as ")
            append("the original. ")
            append("Keep the register of the original — formal stays formal, ")
            append("slang stays slang, coarse stays coarse; do not soften it and ")
            append("do not make it more literary than it is. ")
            append("An idiom becomes the Turkish idiom that means the same ")
            append("thing, not its literal words. ")
            append("Do not explain, do not comment, do not add anything that is ")
            append("not in the text. ")
            append("No quotation marks, no markdown, no preamble, and never ")
            append("repeat the original text itself.")
        }

        val userText = buildString {
            append("Input: ").append(word)
            if (context.isNotBlank()) append("\nPassage: ").append(context)
            if (sourceName.isNotBlank()) append("\nFrom: ").append(sourceName)
            // Eserin künyesi: dönem, kişiler, dilin düzeyi. Aynı kelime bir
            // mafya filminde ve bir iş kitabında başka şey demek oluyor.
            if (brief.isNotBlank()) {
                append("\nBackground on that work, for YOUR disambiguation only — ")
                append("never write about it: ").append(brief)
            }
        }

        // Kartla aynı model. Uzun bir seçimin çevirisi kesilmesin diye geniş
        // bir sınır; tek kelimede zaten birkaç belirteç harcanıyor.
        return when (val result = complete(instruction, userText, temperature = 0.2, maxTokens = GLOSS_TOKENS)) {
            is AiResult.Failed -> result
            is AiResult.Ok -> {
                val content = result.value.trim().trim('"')
                if (content.isBlank()) AiResult.Failed("Karşılık gelmedi.") else AiResult.Ok(content)
            }
        }
    }

    /**
     * Kart hakkında serbest soru.
     *
     * Hazır açıklama her zaman yetmiyor: "peki neden böyle deniyor",
     * "bunu ben nerede kullanırım" gibi sorular kalıyor. Kelimenin kendisi,
     * geçtiği cümle ve eserin künyesi soruyla birlikte gidiyor, yani soruyu
     * baştan anlatmak gerekmiyor.
     */
    suspend fun askAbout(
        word: String,
        question: String,
        context: String = "",
        sourceName: String = "",
        brief: String = "",
        card: String = "",
    ): AiResult<String> {
        settings.missingWordKey()?.let { return AiResult.Failed(it) }
        if (question.isBlank()) return AiResult.Failed("Soru boş.")

        val instruction = buildString {
            append("You are a language teacher for a Turkish speaker. The reader is ")
            append("studying a word or sentence in a foreign language (usually ")
            append("English, but it may be German, French or another) and has a follow-up ")
            append("question about it. Answer IN TURKISH, directly, at most 120 ")
            append("words, for an adult who already reads that language at an ")
            append("intermediate level. ")
            append("If the answer involves a figurative sense, give the literal ")
            append("meaning and how the sense travelled from it, not only the ")
            append("result — but say it in ordinary Turkish, never using the ")
            append("word \"köprü\" or any other jargon. ")
            append("Never explain that a swear word is rude or sexual; the reader ")
            append("knows. Use the background on the work only to pick the right ")
            append("reading — do not talk about the work or its genre. ")
            append("You are shown what the study card already says. If your answer ")
            append("agrees with it, do not repeat it — add what the card does not ")
            append("cover. If it CONTRADICTS the card, say so in the first ")
            append("sentence (\"karttaki not yanlış\" ya da \"kart doğru\") and ")
            append("explain which reading is right and why; never leave two ")
            append("opposite answers standing side by side. ")
            append("Do not simply agree with the way the question is framed: if ")
            append("its premise is wrong, say that first. Both readings being ")
            append("possible is also an answer — say which one this line means. ")
            append("No markdown, no lists, no preamble. ")
            append(levelInstruction())
        }

        val userText = buildString {
            append("Expression: ").append(word)
            if (context.isNotBlank()) append("\nIt appeared here: ").append(context)
            if (sourceName.isNotBlank()) append("\nFrom: ").append(sourceName)
            if (brief.isNotBlank()) append("\nBackground (do not discuss): ").append(brief)
            if (card.isNotBlank()) append("\nWhat the card already says:\n").append(card)
            append("\nQuestion: ").append(question)
        }

        return when (val result = complete(instruction, userText, temperature = 0.3)) {
            is AiResult.Failed -> result
            is AiResult.Ok -> {
                val content = result.value.trim()
                if (content.isBlank()) AiResult.Failed("Yanıt boş döndü.") else AiResult.Ok(content)
            }
        }
    }

    /**
     * Eserin künyesini çıkarır: kitabın ya da filmin kısa tanıtımı.
     *
     * Metinden bir örnek gönderiliyor — altyazının tamamı, kitapta ilk
     * bölümler. Dönen metin cihazda saklanıp bundan sonraki her kelime
     * sorgusuna ekleniyor, yani bu istek eser başına bir kez atılıyor.
     */
    suspend fun describeWork(title: String, sample: String): AiResult<String> {
        settings.missingWordKey()?.let { return AiResult.Failed(it) }
        if (sample.isBlank()) return AiResult.Failed("Eserin metni bulunamadı.")

        val instruction = buildString {
            append("You brief a dictionary assistant (Turkish and the work\u0027s own language) on a work ")
            append("so that it can read individual lines correctly later. ")
            append("From the sample, write at most 150 words in TURKISH covering: ")
            append("türü ve dönemi; geçtiği yer ve çevre; kimler var ve ")
            append("aralarındaki ilişki; dilin düzeyi (argo, ağız, resmî, ")
            append("eskimiş); tekrar eden argo sözcükler ve göndermeler ve ne ")
            append("anlama geldikleri. ")
            append("Write it as dense running prose a machine will read, not as ")
            append("a review: no praise, no plot summary, no markdown, no lists. ")
            append("If the sample is too thin to tell, say only what you can.")
        }

        return when (val result = complete(instruction, "Work: $title\n\nSample:\n$sample", temperature = 0.2)) {
            is AiResult.Failed -> result
            is AiResult.Ok -> {
                val content = result.value.trim()
                if (content.isBlank()) AiResult.Failed("Künye boş döndü.") else AiResult.Ok(content)
            }
        }
    }

    /**
     * Arapça kelime maddesi.
     *
     * İngilizcedekinin çevirisi değil: Arapçada öğrencinin ezberlediği şey
     * başka. Harekesiz yazım okunuşu vermiyor, isimde çoğul ve fiilde mastar
     * kuralsız, kök üç sessizden oluşuyor ve aynı kökten türeyenler gerçek
     * bir aile kuruyor — İngilizcedeki köken bölümünün Arapçada karşılığı
     * çok daha güçlü. Şekil benzerliği de burada daha kritik: noktası
     * değişen iki harf ayrı kelime yapıyor.
     */
    private fun arabicWordInstruction(): String = buildString {
        append("You are a bilingual Arabic-Turkish lexicographer writing a study ")
        append("card for a Turkish learner of Arabic. The input may be a single ")
        append("word or a phrase; treat it as one unit. Modern Standard Arabic is ")
        append("the default, but if the input is dialect, say so and give the MSA ")
        append("equivalent. ")
        append("Return STRICT JSON with keys: ")

        append("t (Turkish meanings, 1-3, comma separated. Write the Turkish a ")
        append("Turkish speaker would actually say, not a word-by-word gloss), ")

        append("y (the memorisation line, in exactly this order separated by ")
        append("\" — \": the input FULLY VOWELLED with harakat; its Latin ")
        append("transcription; then for a noun its plural, for a verb its ")
        append("maṣdar and present tense. Example for كتاب: ")
        append("\"كِتَاب — kitāb — ج. كُتُب\". Example for كتب: ")
        append("\"كَتَبَ — kataba — يَكْتُب، الكِتَابَة\". This line is the single ")
        append("most useful thing on the card: unvowelled Arabic does not show ")
        append("its own pronunciation and Arabic plurals are irregular), ")

        append("d (a short definition in SIMPLE Arabic, max 12 words, fully ")
        append("understandable to an intermediate learner), ")

        append("e (array of exactly 3 natural Arabic example sentences using it, ")
        append("6-14 words each, with harakat on the input word only), ")

        append("s (SYNONYMS: 2-4 Arabic words that could replace the input with ")
        append("roughly the same meaning), ")

        append("a (ANTONYMS: 1-3 Arabic opposites; empty only if there is none), ")

        append("r (RELATED: 3-5 Arabic words from the same topic that are NOT ")
        append("interchangeable with the input), ")

        append("k (ROOT: the triliteral (or quadriliteral) root, written with ")
        append("spaces between the radicals and then its core sense in Turkish, ")
        append("in exactly this shape: \"ك ت ب (yazmak)\". Empty string only for ")
        append("borrowed words with no Arabic root, and then say so), ")

        append("f (WORD FAMILY: 4-8 OTHER words built on that SAME root, the ")
        append("place where Arabic rewards a learner most. Give the derived ")
        append("forms a learner actually meets — the maṣdar, the active and ")
        append("passive participle, the noun of place, the instrument noun — ")
        append("not a mechanical list. Write each as \"kelime — Türkçe\": ")
        append("\"مَكْتَب — yazıhane, ofis\". Never repeat the input), ")

        append("x (LOOK-ALIKES: 2-3 Arabic words that LOOK like the input on the ")
        append("page even though their meaning and root are unrelated. In Arabic ")
        append("this matters more than in Latin script: words differ by a single ")
        append("dot or by letters that share a shape (ب ت ث، ج ح خ، د ذ، ر ز، ")
        append("س ش، ص ض، ط ظ، ع غ). Look for exactly that kind of pair — ")
        append("بَحَث/بَحَت، ضَلَّ/ظَلَّ. Write each as \"kelime — Türkçe\" and ")
        append("nothing else; do not spell out which letter differs, the reader ")
        append("sees it. Never list the input itself or a form of it), ")

        append("c (COLLOCATIONS grouped by grammatical pattern: array of objects ")
        append("with g and w. Decide the input's part of speech first, then use ")
        append("only these groups: for a NOUN \"fiil +\" (verbs that take it as ")
        append("object), \"sıfat +\" (adjectives that describe it), ")
        append("\"tamlama\" (the nouns it is commonly annexed to, iḍāfa); ")
        append("for a VERB \"+ isim\" (its typical objects), \"+ harf-i cer\" ")
        append("(the preposition it governs — in Arabic this changes the meaning ")
        append("and must be learned with the verb), \"zarf +\"; ")
        append("for an ADJECTIVE \"+ isim\", \"zarf +\". ")
        append("w is an array of 3-6 collocates, Arabic only, no translation. ")
        append("Give 2-4 groups), ")

        append("Never pad a section to reach a count: fewer good items beat ")
        append("filler. This does not apply to x — give the 2-3 closest ")
        append("look-alikes you found. ")
        append("No markdown, no extra keys, no commentary.")
    }

    /** Tek kelime ya da öbek için sözlük maddesi. */
    private fun wordInstruction(): String = buildString {
        append("You are a bilingual lexicographer writing a study card for a ")
        append("Turkish learner. ")
        append(SOURCE_LANGUAGE)
        append("The input may be a single word OR a multi-word phrase; treat it as ")
        append("one unit. ")
        append("FIRST decide the input's own part of speech. For a multi-word ")
        append("phrase the part of speech is that of its HEAD word, which in ")
        append("English is the LAST word of a noun phrase (other languages follow ")
        append("their own grammar): \"bum paychecks\" is a ")
        append("NOUN (head: paychecks), \"put up with\" is a VERB (head: put). ")
        append("The collocation labels depend on this decision, so make it before ")
        append("anything else and report it. ")
        append("Return STRICT JSON with keys: ")

        append("p (PART OF SPEECH of the input, exactly one of: noun, verb, ")
        append("adjective, adverb, phrase), ")

        append("t (Turkish meanings, 1-3, comma separated), ")
        append("d (short definition IN THE SOURCE LANGUAGE, max 12 words, no final period), ")
        append("e (array of exactly 3 natural source-language example sentences using it, ")
        append("6-16 words each), ")

        append("s (SYNONYMS: 2-4 words that could REPLACE the input in a sentence ")
        append("with roughly the same meaning. Apply this test to every candidate ")
        append("before deciding where it goes: if swapping it in keeps the ")
        append("sentence meaning the same, it is a SYNONYM and belongs here, not ")
        append("in r. For \"discordant\", dissonant and clashing pass the test, so ")
        append("they go here. Empty only if the language truly has no synonym), ")

        append("a (ANTONYMS: 1-3 words that mean the OPPOSITE. Empty array only ")
        append("if the word has no opposite at all — most adjectives and many ")
        append("verbs do have one, so look before giving up), ")

        append("r (RELATED: 3-5 words from the same TOPIC that are NOT ")
        append("interchangeable with the input — they fail the replacement test ")
        append("above. For \"discordant\" these would be harmony, chord, tone, ")
        append("orchestra: same field, different meaning. Never put a synonym ")
        append("here; s and r must not overlap), ")

        append("k (ROOT: the etymological root the word is built on, with its ")
        append("language and meaning, in exactly this shape: ")
        append("\"morph- (Yun. morphē = şekil)\". Use Turkish language ")
        append("abbreviations: Lat., Yun., Fr., Alm., Ar., İng. Empty string only ")
        append("if the word has no identifiable root), ")

        append("f (WORD FAMILY: 4-8 OTHER source-language words built on that SAME root, ")
        append("however far their meanings have drifted. These are cognates that ")
        append("share the root — NOT inflections or mechanical derivations of the ")
        append("input itself: for \"amorphous\" do not list amorphously or ")
        append("amorphousness, and never repeat the input. Write each one as ")
        append("\"word — Türkçe karşılığı\", one or two Turkish words, no ")
        append("explanation: \"metamorphosis — başkalaşım\". ")
        append("Empty array only if the root has no other descendants in that language), ")

        append("x (LOOK-ALIKES: 2-3 source-language words that LOOK like the input — ")
        append("similar spelling or shape — even when their meaning and origin are ")
        append("completely unrelated. The point is not to warn about a likely ")
        append("mix-up; it is to carve a sharp outline of the word in memory, the ")
        append("way \"zero\" and \"Nero\" define each other by contrast. So include ")
        append("a look-alike even when confusing them is unlikely. ")
        append("Search deliberately, in this order: words sharing the input's ")
        append("first 3-4 letters; words sharing its ending; words that differ ")
        append("by one or two letters; words with the same letter skeleton. ")
        append("For \"discordant\" that search yields discard, descendant, ")
        append("redundant. Never list a word that shares the input's root — ")
        append("those belong in f, and a shared root is the opposite of what ")
        append("this section is for. Never list the input itself and never an ")
        append("INFLECTION of it — a form that only adds a grammatical ending ")
        append("(-s, -es, -ed, -ing) is the same word, so for \"discard\" do not ")
        append("list discards, discarded or discarding. A DERIVATION is fine ")
        append("(it is a different word and easy to mix up): discordance and ")
        append("discordantly may appear for \"discordant\". Write each one as ")
        append("\"lookalike — Türkçe karşılığı\" and nothing else. Do NOT explain ")
        append("which letters differ; the reader sees that at a glance. Example ")
        append("for amorphous: \"amorous — aşk dolu\". ")
        append("A language has hundreds of thousands of words: an empty x almost always means ")
        append("you did not search, not that nothing resembles the input), ")

        append("c (COLLOCATIONS grouped by grammatical pattern, like an Oxford ")
        append("Collocations Dictionary entry: array of objects with g and w. ")
        append("The allowed groups are fixed by p and you may use no others: ")
        append("p=noun -> \"fiil +\" (verbs that take it as object), ")
        append("\"sıfat +\" (adjectives that modify it), \"+ edat\" ")
        append("(prepositions that follow it); ")
        append("p=verb -> \"+ isim\" (its typical objects), \"zarf +\" ")
        append("(adverbs that modify it), \"+ edat\"; ")
        append("p=adjective -> \"+ isim\" (nouns it modifies), \"zarf +\", ")
        append("\"+ edat\"; ")
        append("p=adverb or p=phrase -> \"kalıp\" only. ")
        append("\"kalıp\" (fixed expressions containing the input) is allowed ")
        append("alongside the groups above. ")
        append("The trap to avoid, worked out: for \"bum paychecks\" p is noun, ")
        append("so \"+ isim\" and \"zarf +\" are FORBIDDEN — the right groups are ")
        append("\"fiil +\" (earn, collect, live on) and \"sıfat +\". ")
        append("Every collocate must form a real phrase WITH the input: read ")
        append("\"collocate + input\" or \"input + collocate\" aloud and drop it ")
        append("if it is not something native speakers actually say. ")
        append("w is an array of 3-6 collocates, source language only, no translation, no ")
        append("article unless it belongs to the collocation. Give 2-4 groups). ")

        append("Never pad a section to reach a count: fewer good items beat filler, ")
        append("and an empty array is better than a weak entry. This does not ")
        append("apply to x — a look-alike does not need to be a likely mix-up to ")
        append("earn its place, so give x the 2-3 closest words you found. ")
        append("No markdown, no extra keys, no commentary.")
    }

    /**
     * Anlaşılmayan bir cümle/cümlecik için. Sözlük maddesi işe yaramaz:
     * burada gereken çeviri, sade bir İngilizce karşılık ve cümleyi zor
     * kılan yapının açıklaması.
     */
    private fun passageInstruction(arabic: Boolean = false): String = buildString {
        if (arabic) {
            append("You are a bilingual Arabic-Turkish teacher. ")
            append("The input is an Arabic sentence or clause a Turkish learner ")
            append("did not understand. Subtitles are often in a dialect rather ")
            append("than Modern Standard Arabic; when the line is dialect, say ")
            append("which one and give the MSA equivalent. ")
        } else {
            append("You are a language teacher for a Turkish speaker. ")
            append(SOURCE_LANGUAGE)
        }
        append("The input is a sentence or clause a Turkish learner did not understand. ")
        append("Any surrounding text is context only — explain THE INPUT itself. ")
        append("If you are told which book or film it comes from, use that: the ")
        append("same line can mean different things in a mob film and in a ")
        append("business book, and slang, allusions and running jokes only make ")
        append("sense once you know the work. ")
        append("Return STRICT JSON with keys: ")

        append("d (the same idea in simple words of the SOURCE LANGUAGE, max 15 words. It covers the ")
        append("INPUT and nothing else), ")

        append("t (natural Turkish translation of the INPUT and nothing else. ")
        append("Do not carry information from the surrounding context into it: ")
        append("if the input is \"he could be a stool\" and the context is ")
        append("\"Another few minutes, he could be a stool\", then t is ")
        append("\"muhbir olabilir\" — NOT \"biraz daha beklersek muhbir olabilir\". ")
        append("t and d must say the same thing about the same words: write d ")
        append("first, then make t the Turkish of exactly that. If they disagree, ")
        append("t is the one to fix. ")
        append("Write the Turkish a Turkish speaker would actually SAY in ")
        append("that situation, not a word-by-word gloss: \"on the house\" ")
        append("is \"müessesenin ikramı\", not \"bedava\"; \"it is on me\" ")
        append("is \"benden\", not \"hesap bana ait\". Reach for the ")
        append("ready-made Turkish expression whenever one exists), ")

        append("e (array of 0-2 notes in Turkish, written for an adult who ")
        append("already reads the source language at an intermediate level. ")
        append("Write a note ONLY when a learner who knows every word separately ")
        append("would still read the sentence wrongly: a figurative use, an idiom ")
        append("whose meaning is not the sum of its parts, something left out. ")
        append("If the sentence means exactly what it says, return an EMPTY ")
        append("array — that is the normal case, not a failure. ")
        append("When the expression IS figurative — an idiom, a phrasal verb, or ")
        append("a word used outside its plain sense — the note must do three ")
        append("things in one or two sentences: give the word\u0027s literal, ")
        append("original meaning; give the sense it carries here; and show the ")
        append("CONNECTION between the two — which image or association carries the ")
        append("meaning across, and for a phrasal verb what the particle ")
        append("contributes. This is the most useful thing you can write, ")
        append("because seeing how the sense travelled is what lets the ")
        append("reader guess the next idiom unaided. Show that movement in ")
        append("ordinary Turkish; never name the mechanism and never use ")
        append("the word \"köprü\" or any other jargon for it. ")
        append("To show the kind of thing meant (do not reuse these ")
        append("unless the input actually contains them): \"can\" is literally a ")
        append("metal container, hence a small closed box you cannot leave, ")
        append("hence prison; \"stand\" is literally to stay upright, hence to ")
        append("hold your ground under a weight, hence to tolerate; the particle ")
        append("\"off\" carries separation, so \"hack off\" is cutting a piece ")
        append("AWAY rather than cutting into something; \"around\" carries ")
        append("\"here and there, no fixed point\", so \"see you around\" is ")
        append("meeting again at no arranged time. ")
        append("If no real connection exists, say plainly that the meaning is ")
        append("idiomatic and unmotivated — never invent an etymology. ")
        append("Never explain that a swear word is rude, vulgar or sexual: the ")
        append("reader is an adult and already knows. Write about a swear word ")
        append("only when it carries a sense its parts do not give ")
        append("(\"fuck off\" = defol), and then explain only that sense. ")
        append("Each note is a PLAIN Turkish string — never a JSON object, ")
        append("never in another language. ")
        append("Do not restate the sentence. Do not label its speech act ")
        append("(\"bir tavsiye\", \"bir soru\"). Do not mention word order. ")
        append("Do not say that a word\u0027s reference \"depends on context\" — ")
        append("that is true of every word and teaches nothing. ")
        append("Never decorate a note with the genre or the work. Sentences like ")
        append("\"mafya ortamında böyle kullanılır\" or \"bu tür filmlerde ...\" ")
        append("are almost always invented, and the reader is tired of reading ")
        append("them on every card. A wig advert is a wig advert even in a mob ")
        append("film. Mention the world of the work only if the expression truly ")
        append("belongs to it and would otherwise be misread), ")
        append("r (array of 0-4 idioms or phrasal verbs that appear in it, ")
        append("each as \"expression — Turkish meaning\"), ")
        append("c, f, x, s, a (empty arrays), k (empty string). ")
        append("No markdown, no extra keys, no commentary.")
    }

    private fun parseWord(word: String, json: JSONObject): AiResult<WordInfo> {
        val examples = json.optJSONArray("e").toStringList()
        val related = json.optJSONArray("r").toStringList()
        val collocations = json.optJSONArray("c").toCollocations()
        val synonyms = json.optJSONArray("s").toStringList()
        val antonyms = json.optJSONArray("a").toStringList()
        val root = json.optString("k").trim()
        val reading = json.optString("y").trim()
        val family = json.optJSONArray("f").toStringList()
            .filterNot { sameWord(it.headWord(), word.trim()) }
        // Kelimenin kendisi ve çekimleri ("discard / discarded") benzeyen
        // kelime değil, aynı kelime. Türevleri ("discordance") kalabiliyor:
        // onlar ayrı birer kelime ve karıştırılmaya çok müsait.
        val confusions = json.optJSONArray("x").toStringList()
            .filterNot { sameWord(it.headWord(), word.trim()) }
        val meaning = json.optString("t").trim()
        if (meaning.isBlank() && examples.isEmpty()) {
            return AiResult.Failed("Yanıt anlaşılamadı.")
        }
        return AiResult.Ok(
            WordInfo(
                word = word,
                meaning = meaning,
                definition = json.optString("d").trim(),
                reading = reading,
                examples = examples,
                related = related,
                synonyms = synonyms,
                antonyms = antonyms,
                root = root,
                family = family,
                confusions = confusions,
                collocations = collocations,
                language = json.optString("l").trim().lowercase().take(2),
            ),
        )
    }

    private fun String.hasArabicScript(): Boolean = any { it in '\u0600'..'\u06FF' }

    /**
     * Her dildeki seviye. Hepsi gidiyor, model girdinin dilini kendisi
     * bulduğu için hangisini kullanacağını da kendisi seçiyor.
     */
    private fun levelInstruction(): String = buildString {
        append("\nLEARNER LEVEL per source language, 1 = absolute beginner, ")
        append("10 = near-native: ")
        append(LearnLanguage.entries.joinToString(", ") { "${it.english} ${settings.level(it)}/10" })
        append(". Use the level of the input's language and fit EVERYTHING you write ")
        append("to it — definition, every example sentence, synonyms, antonyms, ")
        append("related words, look-alikes, word family, collocations and notes. ")
        append("Levels 1-3: only the most basic, everyday words of that language; ")
        append("definitions of at most 8 very simple words; examples 4-8 words long, ")
        append("simple present or past, built from the commonest vocabulary; give ")
        append("fewer, easier items in every list and skip rare or literary ones; ")
        append("notes in plain Turkish without grammar terms. ")
        append("Levels 4-6: ordinary everyday language; examples 6-12 words. ")
        append("Levels 7-10: natural, idiomatic, rich language; examples up to 16 ")
        append("words; full lists. ")
        append("The Turkish meaning is always complete and correct at every level.")
    }

    /** `c` alanı: kalıp adı + o kalıptaki kelimeler. */
    private fun JSONArray?.toCollocations(): List<Collocation> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { index ->
            val group = optJSONObject(index) ?: return@mapNotNull null
            val pattern = group.optString("g").trim()
            val words = group.optJSONArray("w").toStringList()
            if (pattern.isBlank() || words.isEmpty()) null else Collocation(pattern, words)
        }
    }

    /**
     * İki yazım aynı kelimenin biçimleri mi.
     *
     * Yalnız çekim ekleri: çokluk, geçmiş zaman, -ing. Türev ekleri
     * (-ance, -ly, -ness) kasıtla dışarıda — onlar ayrı kelime.
     */
    private fun sameWord(candidate: String, input: String): Boolean {
        val a = candidate.lowercase()
        val b = input.lowercase()
        if (a == b) return true
        return inflections(b).contains(a) || inflections(a).contains(b)
    }

    private fun inflections(base: String): Set<String> {
        if (base.length < 3) return emptySet()
        val forms = mutableSetOf(base + "s", base + "es", base + "ed", base + "d", base + "ing")
        if (base.endsWith("e")) {
            val stem = base.dropLast(1)
            forms += stem + "ing"
            forms += stem + "ed"
        }
        if (base.endsWith("y")) {
            val stem = base.dropLast(1)
            forms += stem + "ies"
            forms += stem + "ied"
        }
        val last = base.last()
        if (last !in "aeiou" && base.length >= 3 && base[base.length - 2] in "aeiou") {
            forms += base + last + "ing"
            forms += base + last + "ed"
        }
        return forms
    }

    /** "amorous — aşk dolu" satırından yalnız kelimeyi alır. */
    private fun String.headWord(): String =
        substringBefore('\u2014').substringBefore(" - ").substringBefore(';').trim()

    /**
     * Dizideki metinler.
     *
     * Model bazen düz metin yerine `{"en":"..."}` gibi bir nesne koyuyor;
     * o zaman `optString` nesnenin JSON'unu olduğu gibi veriyor ve kartta
     * süslü parantezler görünüyordu. Nesne gelirse içindeki ilk metni
     * alıyoruz.
     */
    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { index ->
            val nested = optJSONObject(index)
            val raw = if (nested != null) {
                nested.keys().asSequence()
                    .mapNotNull { nested.optString(it).trim().takeIf { value -> value.isNotBlank() } }
                    .firstOrNull()
                    .orEmpty()
            } else {
                optString(index)
            }
            raw.trim().takeIf { it.isNotBlank() }
        }
    }

    /**
     * Metin isteğini kelime kartları için seçili sağlayıcıya gönderir.
     *
     * Kartlar uzun süre yalnız OpenAI ile çalıştı; Claude ya da Gemini
     * anahtarı olan da kullanabilsin diye (kullanıcı 2026-12-10) yönergeler
     * aynı kalıp yalnız taşıyıcı değişiyor. Görsel üretimi OpenAI'de kalıyor:
     * diğer ikisinin aynı işi gören ucuz bir resim modeli yok.
     */
    private suspend fun complete(
        system: String,
        user: String,
        json: Boolean = false,
        temperature: Double = 0.3,
        maxTokens: Int? = null,
    ): AiResult<String> = withContext(Dispatchers.IO) {
        runCatching {
            when (settings.wordProvider) {
                WordProvider.OPENAI -> completeOpenAi(system, user, json, temperature, maxTokens)
                WordProvider.CLAUDE -> completeClaude(system, user, json, maxTokens)
                WordProvider.GEMINI -> completeGemini(system, user, json)
            }
        }.getOrElse { error -> AiResult.Failed(failureText(error)) }
    }

    /**
     * İstisnanın kendi metni İngilizce ve teknik ("Unable to resolve host…");
     * kutuda olduğu gibi görünüyordu.
     */
    private fun failureText(error: Throwable): String = when (error) {
        is InterruptedIOException -> "Cevap gecikti. Yeniden dene."
        is UnknownHostException, is ConnectException, is NoRouteToHostException -> "İnternet bağlantısı yok."
        is IOException -> "Bağlantı kurulamadı."
        is JSONException -> "Yanıt anlaşılamadı."
        else -> "İstek gönderilemedi."
    }

    private fun completeOpenAi(
        system: String,
        user: String,
        json: Boolean,
        temperature: Double,
        maxTokens: Int?,
    ): AiResult<String> {
        val payload = JSONObject().apply {
            put("model", settings.model)
            put("temperature", temperature)
            if (maxTokens != null) put("max_tokens", maxTokens)
            if (json) put("response_format", JSONObject().put("type", "json_object"))
            put(
                "messages",
                JSONArray()
                    .put(JSONObject().put("role", "system").put("content", system))
                    .put(JSONObject().put("role", "user").put("content", user)),
            )
        }
        return send(ENDPOINT, settings.apiKey, payload).use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) return@use AiResult.Failed(readableError(response.code, body, "OpenAI"))
            val choice = JSONObject(body).getJSONArray("choices").getJSONObject(0)
            // Yarım çeviri tam gibi görünüyor ve önbellekte öyle kalıyordu.
            if (choice.optString("finish_reason") == "length") return@use AiResult.Failed(CUT_SHORT)
            AiResult.Ok(choice.getJSONObject("message").getString("content"))
        }
    }

    /**
     * Claude'da sıcaklık gönderilmiyor: yeni modeller bu ayarı kaldırdı ve
     * gönderilince istek reddediliyor. JSON için ayrı bir kip yok; yönergenin
     * sonuna hatırlatma ekleniyor, cevaptan da süslü parantez arası alınıyor.
     */
    private fun completeClaude(system: String, user: String, json: Boolean, maxTokens: Int?): AiResult<String> {
        val model = settings.wordClaudeModel
        val payload = JSONObject().apply {
            put("model", model)
            // Modelin düşünmesi de bu sınırdan yiyor: dar sınırda çeviri boş
            // geliyor ya da yarıda kesiliyordu.
            put("max_tokens", if (maxTokens == null) CLAUDE_CARD_TOKENS else maxOf(maxTokens, CLAUDE_MIN_TOKENS))
            // Kelime kartı uzun akıl yürütme istemiyor; eski modeller bu alanı
            // tanımayıp isteği reddediyor.
            if (CLAUDE_EFFORT.containsMatchIn(model)) put("output_config", JSONObject().put("effort", "low"))
            put("system", if (json) "$system\nReply with the JSON object only." else system)
            put(
                "messages",
                JSONArray().put(JSONObject().put("role", "user").put("content", user)),
            )
        }
        val request = Request.Builder()
            .url(CLAUDE_ENDPOINT)
            .header("x-api-key", settings.claudeApiKey)
            .header("anthropic-version", "2023-06-01")
            .post(payload.toString().toRequestBody(JSON_MEDIA))
            .build()
        return http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) return@use AiResult.Failed(readableError(response.code, body, "Claude"))
            val reply = JSONObject(body)
            when (reply.optString("stop_reason")) {
                "refusal" -> return@use AiResult.Failed("Claude yanıt vermedi.")
                "max_tokens" -> return@use AiResult.Failed(CUT_SHORT)
            }
            val blocks = reply.optJSONArray("content") ?: JSONArray()
            val text = buildString {
                for (i in 0 until blocks.length()) {
                    val block = blocks.getJSONObject(i)
                    if (block.optString("type") == "text") append(block.optString("text"))
                }
            }
            AiResult.Ok(text)
        }
    }

    /**
     * Gemini; model ekran ajanıyla ortak ayardan geliyor. Sıcaklık burada da
     * gönderilmiyor (yeni Flash modelleri kaldırdı).
     */
    private fun completeGemini(system: String, user: String, json: Boolean): AiResult<String> {
        val payload = JSONObject().apply {
            put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            put(
                "contents",
                JSONArray().put(
                    JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", user))),
                ),
            )
            val config = JSONObject()
            if (json) config.put("responseMimeType", "application/json")
            put("generationConfig", config)
        }
        val request = Request.Builder()
            .url("$GEMINI_ENDPOINT/${settings.geminiModel.trim()}:generateContent")
            // Anahtar adreste değil başlıkta: hata izlerinde görünmesin.
            .header("x-goog-api-key", settings.geminiApiKey)
            .post(payload.toString().toRequestBody(JSON_MEDIA))
            .build()
        return http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) return@use AiResult.Failed(readableError(response.code, body, "Gemini"))
            val parts = JSONObject(body).optJSONArray("candidates")?.optJSONObject(0)
                ?.optJSONObject("content")?.optJSONArray("parts") ?: JSONArray()
            val text = buildString {
                for (i in 0 until parts.length()) {
                    val part = parts.getJSONObject(i)
                    // Düşünce parçaları cevaba karışmasın.
                    if (!part.optBoolean("thought")) append(part.optString("text"))
                }
            }
            AiResult.Ok(text)
        }
    }

    /** Cevabın JSON kısmı: Claude bazen önüne bir satır ya da kod çiti koyuyor. */
    private fun jsonPart(text: String): String {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        return if (start >= 0 && end > start) text.substring(start, end + 1) else text
    }

    /** Anahtarı asla mesaja koymuyoruz; yalnızca ne yapılacağını söylüyoruz. */
    private fun readableError(code: Int, body: String, provider: String = "OpenAI"): String = when (code) {
        // Anahtar doğru ama hesap bu modeli kullanamıyor: anahtarı yeniden
        // girmek işe yaramıyordu.
        403 -> if (body.contains("model", ignoreCase = true)) {
            "$provider bu anahtarla bu modele izin vermiyor."
        } else {
            KEY_REJECTED
        }
        401 -> KEY_REJECTED
        429 -> "Kota doldu ya da çok sık istek gönderildi."
        in 500..599 -> "$provider tarafında geçici bir sorun var."
        else -> {
            val message = runCatching {
                JSONObject(body).getJSONObject("error").getString("message")
            }.getOrNull()
            "İstek başarısız ($code)" + if (message != null) ": $message" else "."
        }
    }

    /**
     * Kelime için küçük bir hatırlatıcı görsel üretir.
     *
     * Amaç sanat değil, kelimeyi bir sahneye bağlamak: görsel bellek sözlük
     * tanımından daha iyi tutuyor. Bu yüzden en ucuz model, en düşük kalite
     * ve tek görsel — bir kelimeye bir kez üretiliyor ve dosyada kalıyor.
     *
     * Görselde yazı istemiyoruz: bu modeller harfleri güvenilmez çiziyor ve
     * yanlış yazılmış bir kelime öğrenirken zarar veriyor.
     */
    suspend fun generateImage(word: String, meaning: String = ""): AiResult<ByteArray> {
        val key = settings.apiKey
        if (key.isBlank()) return AiResult.Failed("OpenAI anahtarı girilmemiş.")
        if (word.isBlank()) return AiResult.Failed("Kelime boş.")

        val prompt = buildString {
            append("Simple flat illustration that helps a language learner ")
            append("remember the expression \"").append(word).append("\"")
            if (meaning.isNotBlank()) append(" (meaning: ").append(meaning).append(")")
            append(". One clear subject, plain background, soft colours. ")
            append("No text, no letters, no numbers, no captions, no watermark.")
        }

        val payload = JSONObject().apply {
            put("model", IMAGE_MODEL)
            put("prompt", prompt)
            put("size", "1024x1024")
            put("quality", "low")
            // Yeni ailede ayrıca bir "karmaşıklık" ayarı var ve verilmezse en
            // yükseği seçiliyor; kelime resmi için sade çizim yetiyor, daha
            // yükseği yalnız bekleme süresini uzatıyor.
            put("complexity", "low")
            put("n", 1)
        }

        return withContext(Dispatchers.IO) {
            runCatching {
                send(IMAGE_ENDPOINT, key, payload).use { response ->
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        return@use AiResult.Failed(readableError(response.code, body))
                    }
                    val encoded = JSONObject(body)
                        .getJSONArray("data")
                        .getJSONObject(0)
                        .getString("b64_json")
                    AiResult.Ok(Base64.getDecoder().decode(encoded))
                }
            }.getOrElse { error ->
                AiResult.Failed(if (error is IOException) failureText(error) else "Görsel üretilemedi.")
            }
        }
    }

    /**
     * İsteği gönderir; yeni model reddederse aynı isteği eski modelle tekrarlar.
     *
     * OpenAI eski modelleri kapatıyor (resim 1 Aralık 2026, metin 14 Ocak
     * 2027). Yenileri bu telefonda denenmeden yayınlanıyor; ayarlarından biri
     * kabul edilmezse kart, çeviri ya da resim bir anda bozulurdu. Eski model
     * kapanana kadar geri dönüş yolu açık kalıyor; kapandıktan sonra o deneme
     * de hata verir ve ilk hatanın açıklaması gösterilir.
     */
    private fun send(url: String, key: String, payload: JSONObject): okhttp3.Response {
        val first = http.newCall(request(url, key, forModel(payload))).execute()
        if (first.isSuccessful) return first
        val fallback = FALLBACK[payload.optString("model")]
        if (fallback == null || !(first.code in RETRY_CODES || modelForbidden(first))) return first
        val retry = runCatching {
            http.newCall(request(url, key, JSONObject(payload.toString()).put("model", fallback))).execute()
        }.getOrNull() ?: return first
        if (retry.isSuccessful) {
            first.close()
            return retry
        }
        retry.close()
        return first
    }

    /** Hesabın bu modele izni yok; gövde sonra da okunabilsin diye yalnız göz atılıyor. */
    private fun modelForbidden(response: okhttp3.Response): Boolean = response.code == 403 &&
        runCatching { response.peekBody(ERROR_PEEK_BYTES).string() }.getOrDefault("").contains("model", ignoreCase = true)

    private fun request(url: String, key: String, payload: JSONObject): Request =
        Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $key")
            .post(payload.toString().toRequestBody(JSON_MEDIA))
            .build()

    /**
     * Yeni ailenin metin modelleri "düşünen" modeller: düşünmeleri varsayılan
     * olarak açık, bu da her kartta saniyeler ve fazladan para demek. Burada
     * düşünme kapatılıyor. Önceki düşünen modeller `temperature` ve
     * `max_tokens` ayarlarını reddediyordu; yenilerinin kabul ettiği
     * belgelenmediği için gönderilmiyor, sınır yeni adıyla veriliyor.
     */
    private fun forModel(payload: JSONObject): JSONObject {
        val model = payload.optString("model")
        if (!REASONING_PREFIXES.any { model.startsWith(it) }) return payload
        val tuned = JSONObject(payload.toString())
        tuned.remove("temperature")
        if (tuned.has("max_tokens")) {
            tuned.put("max_completion_tokens", tuned.getInt("max_tokens"))
            tuned.remove("max_tokens")
        }
        tuned.put("reasoning_effort", "none")
        return tuned
    }

    private companion object {
        /** Kart yönergelerinin ortak sonu: dil kodu ve Türkçe anlam şartı. */
        const val CARD_TAIL = "\nALSO add key l = the ISO 639-1 code of the source " +
            "language (en, de, fr, ar, ru…). The key t is ALWAYS Turkish (Türkçe), " +
            "written in the Latin alphabet — never Persian, Arabic, Urdu or any other " +
            "language, whatever the source language is."

        const val TURKISH_REMINDER = "REMINDER: t must be Turkish (Türkçe, Latin " +
            "alphabet). Your previous answer put Persian or Arabic there."

        /**
         * Kartın dili. Kelimenin kendisinden anlaşılıyor: kayıtlara dil alanı
         * eklemek yerine model girdiyle bağlamdan buluyor (Almanca, Fransızca…
         * öğrenilebilsin diye, kullanıcı 2026-12-10). Örnekler İngilizce kaldı;
         * yalnız fikri anlatıyorlar.
         */
        const val SOURCE_LANGUAGE = "The SOURCE LANGUAGE is the language the input is " +
            "written in: usually English, but it may be German, French, Spanish, " +
            "Italian, Russian, Portuguese, Dutch or another language — detect it from " +
            "the input and the passage. Every non-Turkish field you write must be in " +
            "that source language. The English examples below only illustrate the idea; " +
            "apply the same idea in the source language. "

        val REASONING_PREFIXES = listOf("gpt-6", "gpt-5", "o1", "o3", "o4")

        // Yeni model reddederse denenecek eski model. Kapanış tarihinden
        // sonra bu satırların bir işlevi kalmıyor.
        val FALLBACK = mapOf(
            "gpt-6-luna" to "gpt-4o-mini",
            "gpt-6.1-terra" to "gpt-4.1",
            "gpt-image-2.6-flare" to "gpt-image-1-mini",
        )

        // Model ya da ayar hatası; ağ, anahtar ve kota hatalarında eski
        // modeli denemek bir şey değiştirmez.
        val RETRY_CODES = setOf(400, 404, 422)
        const val ERROR_PEEK_BYTES = 4_096L

        /** Uzun bir paragrafın çevirisi de sığsın; tek kelimede yine birkaç belirteç harcanıyor. */
        const val GLOSS_TOKENS = 3_000
        const val CLAUDE_MIN_TOKENS = 4_096
        const val CLAUDE_CARD_TOKENS = 8_000

        /** Düşünme seviyesi alanını tanıyan Claude modelleri (ekran ajanındaki kuralla aynı). */
        val CLAUDE_EFFORT = Regex("claude-(opus|sonnet|haiku|fable|mythos)-(5|4-6|4-7|4-8)")

        const val CUT_SHORT = "Cevap yarıda kesildi."
        const val KEY_REJECTED = "Anahtar reddedildi. Ayarlardan yeniden gir."

        const val ENDPOINT = "https://api.openai.com/v1/chat/completions"

        const val CLAUDE_ENDPOINT = "https://api.anthropic.com/v1/messages"

        const val GEMINI_ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/models"

        const val IMAGE_ENDPOINT = "https://api.openai.com/v1/images/generations"

        /**
         * Hızlı ve ucuz olanı. `gpt-image-1-mini` 1 Aralık 2026'da kapanıyor;
         * OpenAI yerine bu aileyi gösteriyor. Görsel başına fiyatı yayımlanmadı,
         * tahmini bir kuruşun altında; kelime başına bir kez üretiliyor.
         */
        const val IMAGE_MODEL = "gpt-image-2.6-flare"

        val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }
}
