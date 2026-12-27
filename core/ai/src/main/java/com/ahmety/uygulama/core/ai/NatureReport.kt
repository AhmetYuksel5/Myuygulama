package com.ahmety.uygulama.core.ai

import org.json.JSONArray
import org.json.JSONObject

enum class NatureKind(val id: String, val label: String) {
    PLANT("bitki", "Bitki"),
    STONE("tas", "Taş"),
    ;

    companion object {
        fun fromId(id: String?): NatureKind = entries.firstOrNull { it.id == id } ?: PLANT
    }
}

/** Tanıma adayı. [score] 0-100. */
data class NatureCandidate(val name: String, val scientific: String, val score: Int)

data class NatureSection(val title: String, val lines: List<String>)

/** Ekranda gösterilen sonuç; [danger] kırmızı, [cautions] sarı kart olur. */
data class NatureReport(
    val title: String,
    val subtitle: String,
    val candidates: List<NatureCandidate>,
    val selected: Int,
    val danger: List<String>,
    val cautions: List<String>,
    val facts: List<Pair<String, String>>,
    val sections: List<NatureSection>,
)

/**
 * Yemek, demleme ve damıtma bilgisinin gösterilip gösterilmeyeceği.
 *
 * Karar modele bırakılmıyor: zehirli ya da zehri bilinmeyen bir bitkide, tür
 * kesin değilken tarif göstermek insan öldürebilir (baldıran, acı çiğdem).
 * Yapay zekanın kendi verdiği yüzde ölçülmüş bir değer olmadığı için eşiği
 * Pl@ntNet'inkinden yüksek.
 */
fun allowsRecipes(toxicity: String, score: Int, fromPlantNet: Boolean): Boolean =
    toxicity in setOf("yok", "dikkat") && score >= if (fromPlantNet) 60 else 85

/** Kaydedilen ham cevabı ekrana çevirir. Tanınamadıysa null. */
fun natureReport(kind: NatureKind, json: JSONObject): NatureReport? {
    val candidates = json.optJSONArray("candidates").objects().map {
        NatureCandidate(it.text("name"), it.text("scientific"), it.optInt("score").coerceIn(0, 100))
    }.filter { it.name.isNotBlank() || it.scientific.isNotBlank() }
    if (candidates.isEmpty() || !json.optBoolean("recognized", true)) return null
    val selected = json.optInt("selected").coerceIn(0, candidates.lastIndex)
    return if (kind == NatureKind.PLANT) plant(json, candidates, selected) else stone(json, candidates, selected)
}

private fun plant(json: JSONObject, candidates: List<NatureCandidate>, selected: Int): NatureReport {
    val top = candidates[selected]
    val fromPlantNet = json.optBoolean("plantnet")
    val toxicity = json.text("toxicity").lowercase()
    val recipes = allowsRecipes(toxicity, top.score, fromPlantNet)

    val danger = buildList {
        if (toxicity == "zehirli") add(joined("Zehirli", json.text("toxicity_note")))
        json.optJSONArray("lookalikes").objects().filter { it.optBoolean("deadly") }.forEach {
            add(joined("Zehirli benzeri: ${it.text("name")}", it.text("difference")))
        }
    }
    val cautions = buildList {
        add("Bir bilen doğrulamadan yeme, içme")
        if (json.optBoolean("mismatch")) add("Fotoğraf bu türe tam uymuyor")
        if (!recipes && toxicity != "zehirli") add("Tarif gösterilmiyor: tür ya da zehir durumu kesin değil")
        if (json.optBoolean("protected")) add("Koruma altında olabilir, toplama")
        if (toxicity == "dikkat") json.text("toxicity_note").takeIf { it.isNotBlank() }?.let(::add)
        addAll(json.strings("cautions"))
    }
    val sections = buildList {
        section("Ayırt edici özellikler", json.strings("features"))
        // Zehirli bitkide geleneksel kullanım da çıkmıyor: tarif gibi okunuyor.
        if (toxicity != "zehirli") {
            section(
                "Faydası",
                json.optJSONArray("uses").objects().map { joined(it.text("use"), it.text("evidence"), " · ") },
            )
        }
        if (recipes) {
            section("Yemek", json.strings("food"))
            section("Demleme", json.strings("brew"))
            section("Yağ ve damıtma", json.strings("distill"))
        }
        section(
            "Benzerleri",
            json.optJSONArray("lookalikes").objects().filterNot { it.optBoolean("deadly") }
                .map { joined(it.text("name"), it.text("difference")) },
        )
    }
    val facts = buildList {
        fact("Familya", json.text("family"))
        fact("Yöresel adları", json.strings("local_names").joinToString(", "))
        fact("Türü", json.text("habit"))
        fact("Türkiye'de", json.text("range"))
        fact("Zamanı", json.text("season"))
        fact("Kullanılan kısmı", json.text("parts"))
        fact("Tanıyan", if (fromPlantNet) "Pl@ntNet" else "Yapay zeka tahmini")
        fact("Bilgiler", "Yapay zeka yazdı, doğrulanmadı")
    }
    return NatureReport(
        title = top.name.ifBlank { json.text("name").ifBlank { top.scientific } },
        subtitle = top.scientific,
        candidates = candidates,
        selected = selected,
        danger = danger,
        cautions = cautions,
        facts = facts,
        sections = sections,
    )
}

private fun stone(json: JSONObject, candidates: List<NatureCandidate>, selected: Int): NatureReport {
    val top = candidates[selected]
    val value = when (json.text("value").lowercase()) {
        "uzman" -> "Uzmana göster"
        "koleksiyon" -> "Koleksiyonluk"
        "siradan" -> "Sıradan"
        else -> "Belirsiz"
    }
    return NatureReport(
        title = top.name.ifBlank { top.scientific },
        subtitle = json.text("group"),
        candidates = candidates,
        selected = selected,
        danger = json.strings("hazards"),
        cautions = buildList {
            if (json.optBoolean("artifact")) add("Tarihi eser olabilir, yerinden alma")
        },
        facts = buildList {
            fact("Değeri", joined(value, json.text("value_reason")))
            fact("Bileşimi", json.text("composition"))
            fact("Sertliği", json.text("hardness"))
            fact("Türkiye'de", json.text("range"))
            fact("Kullanımı", json.text("usage"))
            fact("Tanıyan", "Yapay zeka tahmini")
        },
        sections = buildList {
            section("Ayırt edici özellikler", json.strings("features"))
            section("Kesinleştirmek için", json.strings("checks"))
        },
    )
}

private fun MutableList<NatureSection>.section(title: String, lines: List<String>) {
    if (lines.isNotEmpty()) add(NatureSection(title, lines))
}

private fun MutableList<Pair<String, String>>.fact(label: String, value: String) {
    if (value.isNotBlank()) add(label to value)
}

private fun joined(head: String, tail: String, separator: String = ": "): String =
    if (tail.isBlank()) head else head + separator + tail

/** optString, JSON null'ını "null" yazısına çeviriyor; ekrana düşmesin. */
private fun JSONObject.text(key: String): String =
    if (isNull(key)) "" else optString(key).trim()

private fun JSONObject.strings(key: String): List<String> {
    val array = optJSONArray(key) ?: return listOf(text(key)).filter { it.isNotBlank() }
    return (0 until array.length()).filterNot { array.isNull(it) }
        .map { array.optString(it).trim() }.filter { it.isNotBlank() }
}

private fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
