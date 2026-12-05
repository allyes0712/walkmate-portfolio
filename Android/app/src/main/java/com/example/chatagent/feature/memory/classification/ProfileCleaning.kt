package com.example.chatagent.feature.memory.classification

import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import com.example.chatagent.feature.memory.data.db.MemoryTopicAssignmentEntity
import com.example.chatagent.feature.memory.data.db.ProfileEntryEntity
import com.example.chatagent.feature.memory.extraction.MemoryProcessingReport
import com.example.chatagent.feature.memory.profile.ProfilePostProcessor
import com.example.chatagent.capability.ai.prompt.PromptRepository
import com.example.chatagent.capability.ai.prompt.ModelPromptFormatter
import com.example.chatagent.feature.history.domain.HistoryItem
import java.security.MessageDigest
import java.time.Instant
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

data class ProfileSource(val claim: AtomicClaimEntity, val spokenAt: Long?, val history: HistoryItem? = null)
data class ProfileGroup(
    val l1Key: String, val l1Label: String, val l2Key: String, val l2Label: String,
    val sources: List<ProfileSource>
)

/** Legacy prompt-based cleaner retained for historical tests; runtime uses GraphProfileProjector. */
object ProfileCleaning {
    private const val TEMPLATE = "memory/memory_profile_cleaning"
    private const val TODO = "PROFILE_CLEANING_TODO"
    const val CURRENT_REVIEW_MS = ProfilePostProcessor.CURRENT_REVIEW_MS

    fun isPromptReady(): Boolean = !PromptRepository.text(TEMPLATE).contains(TODO)

    fun prompt(group: ProfileGroup, modelPath: String): String {
        require(isPromptReady()) { "memory_profile_cleaning.md 프롬프트를 작성해주세요." }
        val input = JSONObject()
            .put("l1", group.l1Key).put("l1_label", group.l1Label)
            .put("l2", group.l2Key).put("l2_label", group.l2Label)
            .put("memories", JSONArray().apply {
                group.sources.forEachIndexed { index, source ->
                    val memory = JSONObject().put("id", sourceRef(index))
                        .put("expression", source.claim.expression)
                        .put("reason", source.claim.reason)
                        .put("profile_type", source.claim.profileType)
                        .put("source_message_at", source.spokenAt?.let { Instant.ofEpochMilli(it).toString() } ?: JSONObject.NULL)
                    ProfileHistoryEvidence.forClaim(source.claim, source.history, group.l1Key)?.let {
                        memory.put("linked_history", it)
                    }
                    put(memory)
                }
            })
        return ModelPromptFormatter.formatPrompt(
            currentPrompt = PromptRepository.render(TEMPLATE, mapOf("GROUP_JSON" to input.toString())),
            systemPrompt = "L2에 연결된 기억을 정리합니다. 지정된 JSON 객체만 반환하세요.",
            enableContextualFollowUp = false,
            modelName = modelPath
        )
    }

    fun parse(group: ProfileGroup, raw: String, now: Long): List<ProfileEntryEntity> {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        require(start >= 0 && end > start) { "프로필 정리 JSON이 없습니다." }
        val entries = JSONObject(raw.substring(start, end + 1)).optJSONArray("entries")
            ?: error("프로필 정리 결과에 entries 배열이 없습니다.")
        require(entries.length() in 1..(group.sources.size * 3)) { "프로필 항목 개수가 올바르지 않습니다." }
        val sourceByRef = group.sources.mapIndexed { index, source -> sourceRef(index) to source }.toMap()
        val sourceById = group.sources.associateBy { it.claim.id }
        val keys = mutableSetOf<String>()
        val conflictsByEntry = mutableListOf<Set<String>>()
        val cleaned = (0 until entries.length()).map { index ->
            val entry = entries.getJSONObject(index)
            val type = entry.getString("type")
            require(type == "current" || type == "preference") { "지원하지 않는 프로필 유형: $type" }
            val subject = entry.getString("subject").trim().take(100)
            val statement = entry.getString("statement").trim().take(300)
            require(subject.isNotBlank() && statement.isNotBlank()) { "프로필 대상·내용이 비어 있습니다." }
            val idsJson = entry.getJSONArray("source_claim_ids")
            val refs = (0 until idsJson.length()).map { idsJson.getString(it) }.distinct()
            require(refs.isNotEmpty()) { "source_claim_ids가 비어 있습니다." }
            val unknownRefs = refs.filterNot { it in sourceByRef }
            require(unknownRefs.isEmpty()) {
                "입력에 없는 source_claim_ids: ${unknownRefs.joinToString()} (사용 가능한 ID: ${sourceByRef.keys.joinToString()})"
            }
            val typeMismatch = refs.filter { sourceByRef.getValue(it).claim.profileType != type }
            require(typeMismatch.isEmpty()) {
                "source_claim_ids ${typeMismatch.joinToString()}의 profile_type이 출력 type=$type 과 다릅니다."
            }
            val ids = refs.map { sourceByRef.getValue(it).claim.id }
            val conflictIdsJson = entry.getJSONArray("conflict_with_claim_ids")
            val conflictRefs = (0 until conflictIdsJson.length()).map { conflictIdsJson.getString(it) }
            require(conflictRefs.distinct().size == conflictRefs.size &&
                conflictRefs.all { it in sourceByRef && it !in refs }) {
                "conflict_with_claim_ids에 입력에 없는 ID, 중복 ID 또는 자기 자신의 ID가 있습니다."
            }
            val conflictIds = conflictRefs.map { sourceByRef.getValue(it).claim.id }
            conflictsByEntry += conflictIds.toSet()
            val subjectKey = subject.lowercase().replace(Regex("[\\s_·.,!?-]+"), "")
            val statementKey = statement.lowercase().replace(Regex("[\\s_·.,!?-]+"), "")
            require(keys.add("$type:$subjectKey:$statementKey")) { "같은 내용의 프로필 항목이 중복됐습니다." }
            val latest = ids.mapNotNull { sourceById.getValue(it).spokenAt }.maxOrNull()
            val status = ProfilePostProcessor.status(type, conflictIds.isNotEmpty(), latest, now)
            ProfileEntryEntity(
                stableId(group, type, subjectKey, statementKey), group.l1Key, group.l1Label,
                group.l2Key, group.l2Label, type, subject, statement, status,
                JSONArray(ids).toString(), latest, now
            )
        }
        val coveredIds = cleaned.flatMap { JSONArray(it.sourceClaimIds).let { ids ->
            (0 until ids.length()).map(ids::getString)
        } }.toSet()
        require(coveredIds == sourceById.keys) {
            "source_claim_ids에서 ${sourceByRef.filterValues { it.claim.id !in coveredIds }.keys.joinToString()} 누락"
        }
        val sourceIdsByEntry = cleaned.map { entry ->
            JSONArray(entry.sourceClaimIds).let { ids -> (0 until ids.length()).map(ids::getString).toSet() }
        }
        conflictsByEntry.forEachIndexed { index, targets ->
            targets.forEach { target ->
                require(sourceIdsByEntry.indices.any { other ->
                    other != index && target in sourceIdsByEntry[other] &&
                        conflictsByEntry[other].any { it in sourceIdsByEntry[index] }
                }) { "상충 관계가 양방향으로 기록되지 않았습니다." }
            }
        }
        val conflictingPairs = mutableSetOf<Pair<Int, Int>>()
        conflictsByEntry.forEachIndexed { index, targets ->
            targets.forEach { target ->
                sourceIdsByEntry.indices.filter { it != index && target in sourceIdsByEntry[it] }
                    .forEach { other -> conflictingPairs += minOf(index, other) to maxOf(index, other) }
            }
        }
        val polarities = explicitPreferencePolarities(group)
        for (left in cleaned.indices) for (right in left + 1 until cleaned.size) {
            if (cleaned[left].type != "preference" || cleaned[right].type != "preference") continue
            val leftPolarity = sourceIdsByEntry[left].mapNotNull(polarities::get).toSet()
            val rightPolarity = sourceIdsByEntry[right].mapNotNull(polarities::get).toSet()
            if ((1 in leftPolarity && -1 in rightPolarity) ||
                (-1 in leftPolarity && 1 in rightPolarity)) conflictingPairs += left to right
        }
        val superseded = mutableSetOf<Int>()
        val unresolved = mutableSetOf<Int>()
        conflictingPairs.forEach { (left, right) ->
            val leftAt = cleaned[left].latestSourceMessageAt
            val rightAt = cleaned[right].latestSourceMessageAt
            when {
                leftAt != null && rightAt != null && leftAt > rightAt -> superseded += right
                leftAt != null && rightAt != null && rightAt > leftAt -> superseded += left
                else -> { unresolved += left; unresolved += right }
            }
        }
        return cleaned.mapIndexed { index, entry ->
            val status = when {
                index in superseded -> "superseded"
                index in unresolved -> "conflict"
                else -> ProfilePostProcessor.status(entry.type, false, entry.latestSourceMessageAt, now)
            }
            if (status == entry.status) entry else ProfileEntryEntity(entry.id, entry.l1Key, entry.l1Label,
                entry.l2Key, entry.l2Label, entry.type, entry.subject, entry.statement, status,
                entry.sourceClaimIds, entry.latestSourceMessageAt, entry.cleanedAt)
        }
    }

    suspend fun run(
        claims: List<AtomicClaimEntity>,
        assignments: List<MemoryTopicAssignmentEntity>,
        modelPath: String,
        claimTime: suspend (AtomicClaimEntity) -> Long?,
        historyForClaim: (AtomicClaimEntity) -> HistoryItem?,
        predict: suspend (String) -> String,
        replace: suspend (ProfileGroup, List<ProfileEntryEntity>) -> Unit,
        onProgress: (Int, Int, String) -> Unit,
        now: Long = System.currentTimeMillis()
    ): MemoryProcessingReport {
        require(isPromptReady()) { "memory_profile_cleaning.md 프롬프트를 작성하고 다시 빌드해주세요." }
        val claimById = claims.filter { it.profileType == "current" || it.profileType == "preference" }
            .associateBy { it.id }
        val grouped = assignments.filter { it.claimId in claimById }.groupBy { it.l1Key to it.l2Key }
        val groups = mutableListOf<ProfileGroup>()
        for ((topic, links) in grouped) {
            val sources = mutableListOf<ProfileSource>()
            for (claim in links.mapNotNull { claimById[it.claimId] }.distinctBy { it.id }) {
                sources += ProfileSource(claim, claimTime(claim) ?: claim.createdAt, historyForClaim(claim))
            }
            groups += ProfileGroup(topic.first, links.first().l1Label, topic.second, links.first().l2Label,
                sources.sortedWith(compareBy({ it.spokenAt ?: Long.MIN_VALUE }, { it.claim.id })))
        }
        groups.sortWith(compareBy({ it.l1Key }, { it.l2Key }))
        var success = 0
        var failed = 0
        var lastError: String? = null
        groups.forEachIndexed { index, group ->
            onProgress(index, groups.size, group.l2Label)
            try {
                require(group.sources.size <= 30) { "${group.l2Label} memory가 30개를 넘어 입력을 나눠야 합니다." }
                val initialPrompt = prompt(group, modelPath)
                val initialResult = predict(initialPrompt)
                val cleaned = try {
                    parse(group, initialResult, now)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    val retryPrompt = initialPrompt + "\n\n이전 JSON 출력이 검증에 실패했습니다: " +
                        error.message.orEmpty().take(300) +
                        "\n입력의 모든 memory id를 source_claim_ids에 최소 한 번 포함하고, " +
                        "원래 profile_type을 유지하세요. 전체 JSON 객체를 다시 출력하세요."
                    parse(group, predict(retryPrompt), now)
                }
                replace(group, cleaned)
                success++
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                failed++
                lastError = "${group.l1Label}/${group.l2Label}: ${error.message ?: "알 수 없는 오류"}".take(250)
            }
        }
        val message = buildString {
            append("L2 ${groups.size}개 프로필 정리: 성공 ${success}개 · 실패 ${failed}개")
            if (failed > 0) append("\n실패한 L2는 기존 프로필을 유지했습니다. 마지막 오류: ${lastError ?: "알 수 없는 오류"}")
        }
        return MemoryProcessingReport(groups.size, success, failed, message)
    }

    private fun stableId(group: ProfileGroup, type: String, subjectKey: String, statementKey: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest("${group.l1Key}|${group.l2Key}|$type|$subjectKey|$statementKey".toByteArray(Charsets.UTF_8))
            .take(16).joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun sourceRef(index: Int): String = "m${index + 1}"

    /** Backstop for explicit opposite preferences about the concrete L2 target. */
    private fun explicitPreferencePolarities(group: ProfileGroup): Map<String, Int> {
        val target = group.l2Label.trim()
        if (target.length < 2 || target in setOf("음식", "활동", "관계", "건강", "기타", "선호")) return emptyMap()
        val positive = Regex("좋아하는|좋아한다|좋아해(?:요)?|선호한다|선호해(?:요)?")
        val negative = Regex("싫다|싫어(?:요|한다|해)?|싫음|좋아하지\\s*않는다|안\\s*좋아해(?:요)?")
        val historical = Regex("예전|과거|그때|한때|옛날")
        val polarities = group.sources.filter { it.claim.profileType == "preference" }.mapNotNull { source ->
            val evidence = "${source.claim.expression} ${source.claim.reason}"
            if (!evidence.contains(target) || historical.containsMatchIn(evidence)) return@mapNotNull null
            val likes = positive.containsMatchIn(evidence)
            val dislikes = negative.containsMatchIn(evidence)
            if (likes == dislikes) null else source.claim.id to (if (likes) 1 else -1)
        }
        return polarities.toMap()
    }
}
