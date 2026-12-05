package com.example.chatagent.feature.chat.retrieval.temporal

import org.json.JSONArray
import org.json.JSONObject

/** Runs existing lexical preprocessing and output validation around the local classifier. */
object TemporalMlInterpreter {
    fun interpret(evidence: TemporalEvidence): TemporalInterpretation =
        interpret(evidence) { TemporalSvmClassifier.bundled.classify(it) }

    internal fun interpret(evidence: TemporalEvidence,
        classify: (String) -> TemporalEvidenceClassification): TemporalInterpretation {
        val startedAt = System.nanoTime()
        val failures = mutableMapOf<String, String>()
        // Calendar preprocessing strips punctuation: preserve unsupported decimal/range
        // syntax before it can turn e.g. 1.5 hours into an apparent integer duration.
        val unsupported = (evidence.dateEvidence + evidence.timeEvidence).filter {
            TemporalQuantityNormalizer.normalize(it).status == "unsupported_numeric_format"
        }.toSet()
        val lexical = DayPartLexicalResolver.preprocess(evidence.copy(
            dateEvidence = evidence.dateEvidence.filterNot { it in unsupported },
            timeEvidence = evidence.timeEvidence.filterNot { it in unsupported }
        ))
        val allowed = (lexical.remainingDateEvidence + lexical.remainingTimeEvidence + unsupported).map(String::trim).distinct()
        val preprocessingFinishedAt = System.nanoTime()
        fun diagnostics(classifications: List<TemporalEvidenceClassification>, unresolved: List<String>, finishedAt: Long): String = buildString {
            appendLine("backend=Local CPU · TF-IDF + LinearSVC v1")
            appendLine("model=temporal/linear_svc_v1.json · char 1–5 gram · 969 features")
            appendLine("preprocessing_ms=${(preprocessingFinishedAt - startedAt) / 1_000_000.0}")
            appendLine("classification_ms=${(finishedAt - preprocessingFinishedAt) / 1_000_000.0} (includes lazy model initialization when needed)")
            appendLine("preprocessing_and_classification_ms=${(finishedAt - startedAt) / 1_000_000.0}")
            appendLine("input_date=${evidence.dateEvidence}; scope=${evidence.dateScope}")
            appendLine("input_time=${evidence.timeEvidence}; scope=${evidence.timeScope}")
            appendLine("lexical_date=${lexical.consumedDateEvidence}")
            appendLine("lexical_time=${lexical.consumedTimeEvidence}")
            if (allowed.isEmpty()) appendLine("classifier=skipped · lexical-only / empty input")
            allowed.forEach { text ->
                val quantity = TemporalQuantityNormalizer.normalize(text)
                val route = when {
                    text in unresolved -> "semantic fallback"
                    classifications.any { it.evidence == text && it.isTemporal } -> "temporal condition"
                    classifications.any { it.evidence == text } -> "non-temporal classification"
                    else -> "unclassified"
                }
                appendLine("evidence=$text")
                appendLine("  normalized=${quantity.normalized}; amount=${quantity.amount}; status=${quantity.status}; route=$route")
                failures[text]?.let { appendLine("  classifier_error=$it") }
            }
        }.trimEnd()
        if (allowed.isEmpty()) return TemporalInterpretation(lexical = lexical,
            prompt = diagnostics(emptyList(), emptyList(), preprocessingFinishedAt))
        val unresolved = mutableListOf<String>()
        val classifications = allowed.mapNotNull { text ->
            val quantity = TemporalQuantityNormalizer.normalize(text)
            if (quantity.status in setOf("multiple", "unsupported_numeric_format")) {
                unresolved += text
                null
            } else runCatching { classify(text) }.fold({ it }, { error ->
                failures[text] = "${error.javaClass.simpleName}: ${error.message}"
                unresolved += text
                null
            })
        }
        val finishedAt = System.nanoTime()
        val raw = JSONObject().put("conditions", JSONArray(classifications.map { it.toJson() }))
            .put("semantic_evidence", JSONArray(unresolved)).toString(2)
        val prompt = diagnostics(classifications, unresolved, finishedAt)
        val parsed = TemporalInterpretationParser.parse(raw, prompt)
        val conditions = parsed.conditions.filter { it.evidence.trim() in allowed }
        val semantic = parsed.semanticEvidence.map(String::trim).filter { it in allowed }
        val classified = (parsed.classifications.map { it.evidence.trim() } + conditions.map { it.evidence.trim() } + semantic).toSet()
        return TemporalInterpretation(
            conditions = conditions.distinctBy { it.evidence to it.unit },
            classifications = parsed.classifications.filter { it.evidence.trim() in allowed }.distinctBy { it.evidence },
            semanticEvidence = (semantic + allowed.filterNot { it in classified }).distinct(),
            rawResult = raw, prompt = prompt, lexical = lexical
        )
    }
}

internal fun TemporalEvidenceClassification.toJson(): JSONObject = JSONObject()
    .put("evidence", evidence).put("is_temporal", isTemporal)
    .put("direction", direction ?: JSONObject.NULL).put("amount", amount ?: JSONObject.NULL)
    .put("unit", unit ?: JSONObject.NULL).put("mode", mode ?: JSONObject.NULL)
    .put("approximate", approximate)
