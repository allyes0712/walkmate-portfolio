package com.example.chatagent.feature.memory.profile

import com.example.chatagent.feature.memory.classification.ProfileHistoryEvidence
import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import com.example.chatagent.feature.memory.data.db.MemoryClaimRelationEntity
import com.example.chatagent.feature.memory.data.db.MemoryTopicAssignmentEntity
import com.example.chatagent.feature.memory.data.db.ProfileEntryEntity
import com.example.chatagent.feature.history.domain.HistoryItem
import java.security.MessageDigest
import java.util.Locale
import org.json.JSONArray

/** Projects already classified memories and reviewed L3 relations without another model call. */
object GraphProfileProjector {
    fun fingerprint(claims: List<AtomicClaimEntity>, times: Map<String, Long>): String = digest(
        claims.sortedBy { it.id }.joinToString("\u001e") {
            listOf(it.id, it.expression, it.reason, it.profileType,
                (times[it.id] ?: it.createdAt).toString()).joinToString("\u001f")
        }
    )

    fun project(assignments: List<MemoryTopicAssignmentEntity>, claims: List<AtomicClaimEntity>,
                relations: List<MemoryClaimRelationEntity>, times: Map<String, Long>,
                historyForClaim: (AtomicClaimEntity) -> HistoryItem? = { null },
                now: Long = System.currentTimeMillis(),
                includeAllFacts: Boolean = false,
                allowedHistoryFields: Set<String>? = null): List<ProfileEntryEntity> {
        val eligible = claims.distinctBy { it.id }
            .filter { includeAllFacts || it.profileType in setOf("current", "preference") }
        val byId = eligible.associateBy { it.id }
        val representative = eligible.associate { it.id to it.id }.toMutableMap()
        fun root(id: String): String {
            val parent = representative.getValue(id)
            if (parent == id) return id
            return root(parent).also { representative[id] = it }
        }
        fun unite(a: String, b: String) {
            val left = root(a)
            val right = root(b)
            if (left != right) representative[right] = left
        }
        val valid = relations.filter { it.sourceClaimId in byId && it.targetClaimId in byId &&
            (includeAllFacts || byId.getValue(it.sourceClaimId).profileType == byId.getValue(it.targetClaimId).profileType) }
        valid.filter { it.relationType == "EQUIVALENT" }
            .forEach { unite(it.sourceClaimId, it.targetClaimId) }
        val refinements = valid.filter { it.relationType == "REFINES" }
        val refinersByTarget = refinements.groupBy { root(it.targetClaimId) }
        val mergedRefiners = mutableSetOf<String>()
        refinersByTarget.forEach { (targetRoot, edges) ->
            val sourceRoots = edges.map { root(it.sourceClaimId) }.filter { it != targetRoot }.distinct()
            if (sourceRoots.size == 1) {
                mergedRefiners += edges.filter { root(it.sourceClaimId) == sourceRoots.single() }
                    .map { it.sourceClaimId }
                unite(sourceRoots.single(), targetRoot)
            }
        }
        val groups = eligible.groupBy { root(it.id) }.values
        val supersededRoots = valid.filter { it.relationType == "SUPERSEDES" }
            .mapTo(mutableSetOf()) { root(it.targetClaimId) }
        val conflicts = valid.filter { it.relationType == "CONTRADICTS" &&
            root(it.sourceClaimId) !in supersededRoots && root(it.targetClaimId) !in supersededRoots }
            .flatMapTo(mutableSetOf()) { listOf(it.sourceClaimId, it.targetClaimId) }
        val topicsByClaim = assignments.groupBy { it.claimId }
        return groups.mapNotNull { group ->
            if (root(group.first().id) in supersededRoots) return@mapNotNull null
            val live = group
            val chosen = live.sortedWith(compareByDescending<AtomicClaimEntity> { it.id in mergedRefiners }
                .thenByDescending { times[it.id] ?: it.createdAt }.thenBy { it.id }).first()
            val ids = group.map { it.id }.sorted()
            val latest = live.maxOfOrNull { times[it.id] ?: it.createdAt }
            val status = ProfilePostProcessor.status(chosen.profileType,
                group.any { it.id in conflicts }, latest, now)
            val suffix = live.sortedWith(compareByDescending<AtomicClaimEntity> {
                times[it.id] ?: it.createdAt
            }.thenBy { it.id }).firstNotNullOfOrNull { source ->
                evidenceSuffix(source, historyForClaim(source), allowedHistoryFields).takeIf(String::isNotBlank)
            }.orEmpty()
            val statement = chosen.expression.trim().let { if (suffix.isEmpty()) it else "$it ($suffix)" }.take(300)
            val topic = topicsByClaim[chosen.id]?.minByOrNull { it.l1Key }
            ProfileEntryEntity(digest("fact-v2|${chosen.profileType}|${ids.joinToString()}").take(32),
                topic?.l1Key.orEmpty(), topic?.l1Label.orEmpty(), "", "", chosen.profileType,
                chosen.topic.orEmpty(), statement, status, JSONArray(ids).toString(), latest, now)
        }.sortedWith(compareBy({ it.type }, { it.subject }, { it.id }))
    }

    private fun evidenceSuffix(claim: AtomicClaimEntity, history: HistoryItem?, allowed: Set<String>?): String {
        if (allowed != null && allowed.isEmpty()) return ""
        val evidence = ProfileHistoryEvidence.forClaim(claim, history) ?: return ""
        if (allowed != null) {
            val fields = mapOf("weather" to setOf("WEATHER"), "media" to setOf("MEDIA"),
                "location" to setOf("LOCATION"), "walk" to setOf("ACTIVITY", "WALK", "DISTANCE", "DURATION"),
                "route" to setOf("ROUTE", "DISTANCE"))
            fields.forEach { (field, triggers) -> if (allowed.none { it in triggers }) evidence.remove(field) }
        }
        val parts = mutableListOf<String>()
        evidence.optJSONObject("weather")?.let { weather ->
            val temperature = weather.optDouble("temperature_c", Double.NaN)
            val condition = weather.optString("condition")
            val summary = listOfNotNull(temperature.takeIf { it.isFinite() }
                ?.let { String.format(Locale.US, "%.1f°C", it) },
                condition.takeIf { it.isNotBlank() }).joinToString(" ")
            if (summary.isNotBlank()) parts += "기록 날씨: $summary"
        }
        evidence.optJSONObject("media")?.let { media ->
            val summary = listOf(media.optString("title"), media.optString("artist"))
                .filter(String::isNotBlank).joinToString(" · ")
            if (summary.isNotBlank()) parts += "기록 음악: $summary"
        }
        evidence.optJSONObject("location")?.optString("address")?.takeIf(String::isNotBlank)
            ?.let { parts += "기록 장소: $it" }
        evidence.optJSONObject("walk")?.let { walk ->
            if (allowed == null || allowed.any { it in setOf("ACTIVITY", "WALK", "DISTANCE") }) {
                walk.optDouble("distance_m", Double.NaN).takeIf { it.isFinite() }
                    ?.let { parts += "산책 거리: ${it.toInt()}m" }
            }
            if (allowed != null && allowed.any { it in setOf("ACTIVITY", "WALK", "DURATION") }) {
                walk.optDouble("duration_seconds", Double.NaN).takeIf { it.isFinite() }
                    ?.let { parts += "산책 시간: ${(it / 60).toInt()}분" }
            }
        }
        evidence.optJSONObject("route")?.let { route ->
            val distance = route.optDouble("distance_m", Double.NaN)
            if (distance.isFinite()) parts += "경로 거리: ${distance.toInt()}m"
            route.optJSONArray("speed_regimes")?.let { speeds ->
                val values = (0 until speeds.length()).map { speeds.optString(it) }.filter(String::isNotBlank)
                if (values.isNotEmpty()) parts += "속도 구간: ${values.joinToString("/")}"
            }
        }
        return parts.joinToString(", ").take(160)
    }

    private fun digest(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
