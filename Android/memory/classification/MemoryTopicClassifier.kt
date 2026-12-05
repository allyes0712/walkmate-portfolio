package com.example.chatagent.feature.memory.classification

import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import com.example.chatagent.feature.memory.data.db.MemoryTopicAssignmentEntity
import com.example.chatagent.capability.ai.prompt.PromptRepository
import com.example.chatagent.capability.ai.prompt.ModelPromptFormatter
import java.text.Normalizer
import org.json.JSONArray
import org.json.JSONObject

data class MemoryTopicPair(
    val l1Key: String,
    val l1Label: String,
    val l2Key: String,
    val l2Label: String
)

/** Converts a local model's topic pairs into durable, shared graph nodes. */
object MemoryTopicClassifier {
    private val domains = mapOf(
        "time" to ("TIME" to "시간"), "시간" to ("TIME" to "시간"),
        "location" to ("LOCATION" to "장소"), "장소" to ("LOCATION" to "장소"), "식당" to ("LOCATION" to "장소"),
        "media" to ("MEDIA" to "미디어"), "음악" to ("MEDIA" to "미디어"),
        "photo" to ("PHOTO" to "사진"), "사진" to ("PHOTO" to "사진"),
        "walk" to ("ACTIVITY" to "활동"), "activity" to ("ACTIVITY" to "활동"), "활동" to ("ACTIVITY" to "활동"),
        "route" to ("ROUTE" to "경로"), "경로" to ("ROUTE" to "경로"),
        "weather" to ("WEATHER" to "날씨"), "날씨" to ("WEATHER" to "날씨"),
        "visualtheme" to ("VISUAL_THEME" to "시각 테마"),
        "colorfind" to ("COLOR_FIND" to "색상 탐색"),
        "relationship" to ("RELATIONSHIP" to "관계"), "관계" to ("RELATIONSHIP" to "관계"),
        "food" to ("FOOD" to "음식"), "음식" to ("FOOD" to "음식"),
        "work" to ("WORK" to "업무"), "업무" to ("WORK" to "업무"),
        "mood" to ("MOOD" to "감정"), "감정" to ("MOOD" to "감정"),
        "physical" to ("PHYSICAL" to "신체"), "신체" to ("PHYSICAL" to "신체"),
        "health" to ("HEALTH" to "건강"), "건강" to ("HEALTH" to "건강"),
        "illness" to ("HEALTH" to "건강"), "질병" to ("HEALTH" to "건강"),
        "shopping" to ("SHOPPING" to "쇼핑"), "구매" to ("SHOPPING" to "쇼핑")
    )
    private val aliases = mapOf(
        "WEATHER" to mapOf("더움" to "더위", "무더위" to "더위", "더운날씨" to "더위", "추움" to "추위"),
        "ACTIVITY" to mapOf("산책하기" to "산책", "걷기" to "산책", "걷는것" to "산책"),
        "FOOD" to mapOf("굴국밥" to "굴국밥", "콩나물오징어국밥" to "콩나물오징어국밥")
    )

    /** Run the user-provided L1 prompt, then one L2 pass with all selected L1s. */
    suspend fun classify(
        claim: AtomicClaimEntity,
        existing: List<MemoryTopicAssignmentEntity>,
        modelPath: String,
        predict: suspend (String) -> String,
        trace: (String) -> Unit = {}
    ): List<MemoryTopicPair> {
        val l1Names = generate(
            buildL1Prompt(claim, modelPath, existing),
            retryPrompt("L1", claim, null, modelPath), "L1", predict, trace, ::parseL1
        )
        if (l1Names.isEmpty()) return emptyList()
        val selectedKeys = l1Names.map { domains[key(it)]?.first ?: "SEMANTIC:${key(it)}" }.toSet()
        val known = existing.filter { it.l1Key in selectedKeys }
        return generate(
            buildL2Prompt(claim, l1Names, known, modelPath),
            retryPrompt("L2", claim, l1Names, modelPath), "L2", predict, trace
        ) { raw ->
            parse(raw, known).also { parsed ->
                require(parsed.all { it.l1Key in selectedKeys }) {
                    "선택되지 않은 L1이 L2 결과에 있습니다: ${parsed.filterNot { it.l1Key in selectedKeys }.joinToString { it.l1Key }}"
                }
            }
        }
    }

    fun buildL1Prompt(claim: AtomicClaimEntity, modelPath: String,
                      existing: List<MemoryTopicAssignmentEntity> = emptyList()): String =
        ModelPromptFormatter.formatPrompt(
            PromptRepository.render("memory/memory_topic_l1", mapOf(
                "TEXT_JSON" to JSONObject.quote(claim.expression.take(600)),
                "ORIGINAL_TOPIC_JSON" to JSONObject.quote(claim.topic.take(120)),
                "HISTORY_FIELDS_JSON" to (claim.historyFields.takeIf { runCatching { JSONArray(it) }.isSuccess } ?: "[]"),
                "ADDITIONAL_L1_JSON" to JSONArray(existing.asSequence()
                    .filter { it.l1Key.startsWith("SEMANTIC:") }
                    .map { it.l1Label }.distinct().take(30).toList()).toString()
            )),
            systemPrompt = "기억의 L1 영역을 분류합니다. JSON 객체만 반환하세요.",
            enableContextualFollowUp = false, modelName = modelPath)

    fun buildL2Prompt(claim: AtomicClaimEntity, l1Names: List<String>,
                      existing: List<MemoryTopicAssignmentEntity>, modelPath: String): String =
        ModelPromptFormatter.formatPrompt(
            PromptRepository.render("memory/memory_topic_l2", mapOf(
                "TEXT_JSON" to JSONObject.quote(claim.expression.take(600)),
                "ORIGINAL_TOPIC_JSON" to JSONObject.quote(claim.topic.take(120)),
                "SELECTED_L1_JSON" to JSONArray(l1Names).toString(),
                "EXISTING_L2_JSON" to JSONArray().apply {
                    existing.distinctBy { it.l1Key to it.l2Key }.take(30).forEach { topic ->
                        put(JSONObject().put("l1", l1Names.first { name ->
                            (domains[key(name)]?.first ?: "SEMANTIC:${key(name)}") == topic.l1Key
                        }).put("l2", topic.l2Label))
                    }
                }.toString()
            )),
            systemPrompt = "선택된 L1의 L2만 분류합니다. JSON 객체만 반환하세요.",
            enableContextualFollowUp = false, modelName = modelPath)

    fun parseL1(raw: String): List<String> {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        require(start >= 0 && end > start) { "L1 분류 JSON이 없습니다." }
        val values = JSONObject(raw.substring(start, end + 1)).optJSONArray("l1")
            ?: error("L1 분류 결과에 l1 배열이 없습니다.")
        require(values.length() <= 8) { "L1은 최대 8개여야 합니다." }
        val names = (0 until values.length()).map { values.optString(it).trim().take(80) }
            .filterNot { key(it) == "feeling" }
            .distinctBy { domains[key(it)]?.first ?: key(it) }
        require(values.length() == 0 || (names.isNotEmpty() && names.all { it.isNotBlank() })) {
            "유효한 L1 이름이 없습니다."
        }
        return names
    }

    private fun retryPrompt(stage: String, claim: AtomicClaimEntity, l1Names: List<String>?, modelPath: String): String =
        ModelPromptFormatter.formatPrompt(
            if (stage == "L1")
                """기억의 핵심 영역만 JSON으로 반환하세요. 형식: {"l1":["food"]}
                복수 핵심 영역이면 배열에 각각 넣으세요. 배경이나 기록 연결만으로 날씨·장소를 추가하지 마세요.
                기억: ${JSONObject.quote(claim.expression.take(400))}
                임시 주제: ${JSONObject.quote(claim.topic.take(120))}
                연결된 History 영역: ${claim.historyFields.takeIf { runCatching { JSONArray(it) }.isSuccess } ?: "[]"}"""
            else
                """선택된 L1 ${JSONArray(l1Names)} 안의 구체적인 주제만 JSON으로 반환하세요.
                형식: {"topics":[{"l1":${JSONObject.quote(l1Names?.firstOrNull() ?: "")},"l2":"구체적인 대상"}]}
                l1은 반드시 선택된 목록의 이름을 쓰고, l2는 다른 짧은 명사형으로 쓰세요.
                기억: ${JSONObject.quote(claim.expression.take(400))}""",
            systemPrompt = "주제를 분류합니다. JSON 객체만 반환하세요.",
            enableContextualFollowUp = false, modelName = modelPath)

    private suspend fun <T> generate(
        prompt: String, retryPrompt: String, stage: String,
        predict: suspend (String) -> String, trace: (String) -> Unit, parse: (String) -> T
    ): T {
        val raw = predict(prompt)
        trace("$stage raw=${raw.take(1200)}")
        val first = runCatching { parse(raw) }
        first.getOrNull()?.let { return it }
        val retryRaw = predict(retryPrompt)
        trace("$stage retry_raw=${retryRaw.take(1200)}")
        return try { parse(retryRaw) }
        catch (error: Exception) {
            throw IllegalArgumentException("$stage 실패: ${error.message} (첫 출력: ${first.exceptionOrNull()?.message})", error)
        }
    }

    fun parse(raw: String, existing: List<MemoryTopicAssignmentEntity> = emptyList()): List<MemoryTopicPair> {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        require(start >= 0 && end > start) { "Topic 분류 JSON이 없습니다." }
        val topics = JSONObject(raw.substring(start, end + 1)).optJSONArray("topics")
            ?: error("Topic 분류 결과에 topics 배열이 없습니다.")
        require(topics.length() <= 8) { "Topic은 최대 8개여야 합니다." }
        val result = linkedMapOf<Pair<String, String>, MemoryTopicPair>()
        for (index in 0 until topics.length()) {
            val item = topics.optJSONObject(index)
                ?: error("${index + 1}번째 Topic이 JSON 객체가 아닙니다.")
            val l1 = item.optString("l1").trim().take(80)
            val l2 = item.optString("l2").trim().take(120)
            if (key(l1) == "feeling") continue
            require(l1.isNotBlank() && l2.isNotBlank()) {
                "${index + 1}번째 Topic의 L1 또는 L2가 비어 있습니다: l1='${l1.take(40)}', l2='${l2.take(40)}'."
            }
            require(key(l1) != key(l2)) {
                "${index + 1}번째 Topic의 L1과 L2가 같습니다: l1='${l1.take(40)}', l2='${l2.take(40)}'."
            }
            val mapped = domains[key(l1)]
            val l1Key = mapped?.first ?: "SEMANTIC:${key(l1)}"
            val l1Label = mapped?.second ?: l1
            val canonicalL2 = aliases[l1Key]?.get(key(l2)) ?: l2
            val l2Key = key(canonicalL2)
            val known = existing.firstOrNull { it.l1Key == l1Key && it.l2Key == l2Key }
            result[l1Key to l2Key] = MemoryTopicPair(
                l1Key, known?.l1Label ?: l1Label, l2Key, known?.l2Label ?: canonicalL2
            )
        }
        require(topics.length() == 0 || result.isNotEmpty()) { "feeling 외에 직접 드러난 주제가 없습니다." }
        return result.values.toList()
    }

    private fun key(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFKC)
        .lowercase().replace(Regex("[\\s_·.,!?-]+"), "")
}
