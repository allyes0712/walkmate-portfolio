package com.example.chatagent.feature.chat.retrieval.temporal

import java.util.Locale
import kotlin.math.ln
import kotlin.math.sqrt
import org.json.JSONObject

/** Exact inference port of the exported sklearn TF-IDF + LinearSVC pipeline. */
internal class TemporalSvmClassifier private constructor(json: JSONObject) {
    private data class Head(val labels: List<Any?>, val weights: List<DoubleArray>, val bias: DoubleArray) {
        fun predict(features: Map<Int, Double>): Any? {
            val scores = weights.mapIndexed { i, row -> bias[i] + features.entries.sumOf { (id, v) -> row[id] * v } }
            val index = if (weights.size == 1) { if (scores.single() > 0) 1 else 0 }
                else scores.indices.maxByOrNull { scores[it] }!!
            return labels[index]
        }
    }
    private val vocabulary: Map<String, Int>
    private val idf: DoubleArray
    private val heads: Map<String, Head>
    // Android's ICU regex does not support Java's (?U) flag. Spell out the
    // Unicode White_Space set to preserve the exported TF-IDF preprocessing.
    private val whitespace = Regex("[\\u0009-\\u000D\\u0020\\u0085\\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000]{2,}")

    init {
        require(json.getInt("version") == 1 && json.getInt("ngram_min") == 1 && json.getInt("ngram_max") == 5)
        require(json.getBoolean("lowercase") && json.getBoolean("sublinear_tf") && json.getString("norm") == "l2")
        val vocab = json.getJSONObject("vocabulary")
        vocabulary = vocab.keys().asSequence().associateWith { vocab.getInt(it) }
        val idfs = json.getJSONArray("idf")
        idf = DoubleArray(idfs.length()) { idfs.getDouble(it) }
        require(vocabulary.size == idf.size && vocabulary.values.toSet() == idf.indices.toSet())
        val headJson = json.getJSONObject("heads")
        heads = FIELDS.associateWith { field ->
            val h = headJson.getJSONObject(field)
            val labels = h.getJSONArray("classes").let { a -> (0 until a.length()).map { if (a.isNull(it)) null else a.get(it) } }
            val coefficients = h.getJSONArray("coefficients")
            val weights = (0 until coefficients.length()).map { i ->
                val row = coefficients.getJSONArray(i)
                require(row.length() == idf.size)
                DoubleArray(row.length()) { row.getDouble(it) }
            }
            val intercepts = h.getJSONArray("intercepts")
            require(intercepts.length() == weights.size && weights.size == (if (labels.size == 2) 1 else labels.size))
            Head(labels, weights, DoubleArray(intercepts.length()) { intercepts.getDouble(it) })
        }
    }

    fun classify(evidence: String): TemporalEvidenceClassification {
        val quantity = TemporalQuantityNormalizer.normalize(evidence)
        val text = whitespace.replace(quantity.normalized.lowercase(Locale.ROOT), " ")
        // sklearn uses Unicode code points, not UTF-16 code units (e.g. emoji).
        val chars = text.codePoints().toArray().map { String(Character.toChars(it)) }
        val counts = mutableMapOf<Int, Int>()
        for (n in 1..5) for (start in 0..(chars.size - n)) {
            val term = chars.subList(start, start + n).joinToString("")
            vocabulary[term]?.let { counts[it] = (counts[it] ?: 0) + 1 }
        }
        val unscaled = counts.mapValues { (id, count) -> (1.0 + ln(count.toDouble())) * idf[id] }
        val norm = sqrt(unscaled.values.sumOf { it * it })
        val features = if (norm == 0.0) emptyMap() else unscaled.mapValues { it.value / norm }
        val values = heads.mapValues { it.value.predict(features) }
        val amount = if (values["amount"] == TemporalQuantityNormalizer.COPY_AMOUNT) quantity.amount
            else (values["amount"] as? Number)?.toInt()
        return TemporalEvidenceClassification(evidence, values["is_temporal"] as Boolean,
            (values["direction"] as? Number)?.toInt(), amount, values["unit"] as? String,
            values["mode"] as? String, values["approximate"] as Boolean)
    }

    companion object {
        private val FIELDS = listOf("is_temporal", "direction", "amount", "unit", "mode", "approximate")
        val bundled: TemporalSvmClassifier by lazy {
            val text = checkNotNull(TemporalSvmClassifier::class.java.getResourceAsStream("/temporal/linear_svc_v1.json")) {
                "Missing temporal SVM resource"
            }.bufferedReader(Charsets.UTF_8).use { it.readText() }
            TemporalSvmClassifier(JSONObject(text))
        }
    }
}
