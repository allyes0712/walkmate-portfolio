package com.example.chatagent.feature.chat.context

import com.example.chatagent.feature.memory.domain.ContextEntityRef
import com.example.chatagent.feature.memory.domain.ContextEntityType

import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.chat.retrieval.query.QueryCondition

data class EntityContextUpdate(val active: List<ContextEntityRef>, val linked: List<ContextEntityRef>)

/** Resolves only explicit named subjects and unambiguous typed follow-ups. */
object EntityContextResolver {
    private val mediaReference = Regex("그\\s*(노래|곡|음악)|아까\\s*(노래|곡|음악)")
    private val weatherReference = Regex("그\\s*(날씨|비|눈)|아까\\s*(날씨|비|눈)")
    private val locationReference = Regex("그\\s*(장소|곳|동네)|거기|그곳")
    private val routeReference = Regex("그\\s*(길|경로|코스)|아까\\s*(길|경로|코스)")
    private val genericReference = Regex("그거|그것|아까\\s*말한")
    private val clear = Regex("다른\\s*(얘기|주제)|그\\s*얘기\\s*말고|아무\\s*기록")

    fun startsStandaloneSubject(text: String, linked: List<ContextEntityRef>): Boolean =
        linked.isNotEmpty() && linked.all { it.historyId == null } &&
            !Regex("그날|그때|저날|이날|당시|그\\s*기록|아까\\s*기록|그\\s*(노래|길|장소)")
                .containsMatchIn(text)

    fun update(text: String, previous: List<ContextEntityRef>, histories: List<HistoryItem> = emptyList(),
               conditions: List<QueryCondition> = emptyList(), previousAssistantText: String? = null): EntityContextUpdate {
        if (clear.containsMatchIn(text)) return EntityContextUpdate(emptyList(), emptyList())
        val explicit = (explicit(text, histories) + conditions.mapNotNull { condition ->
            val type = runCatching { ContextEntityType.valueOf(condition.field.uppercase()) }.getOrNull()
                ?: return@mapNotNull null
            val value = condition.value.trim()
            if (condition.referenceOnly || value.length < 2 || condition.evidence.isBlank() || condition.evidence !in text ||
                (value !in text && previous.none { it.type == type && it.key == ContextEntityRef.normalizedKey(value) }) ||
                value in setOf("그 노래", "그 장소", "그 길", "그 날씨")) return@mapNotNull null
            ContextEntityRef.of(type, value, confidence = 0.8f, evidence = condition.evidence)
        }).distinctBy { it.type to it.key }.take(4)
        val referencedTypes = buildSet {
            if (mediaReference.containsMatchIn(text)) add(ContextEntityType.MEDIA)
            if (weatherReference.containsMatchIn(text)) add(ContextEntityType.WEATHER)
            if (locationReference.containsMatchIn(text)) add(ContextEntityType.LOCATION)
            if (routeReference.containsMatchIn(text)) add(ContextEntityType.ROUTE)
        }
        val assistantMedia = if (mediaReference.containsMatchIn(text) && previous.none { it.type == ContextEntityType.MEDIA })
            resolveAssistantMedia(previousAssistantText.orEmpty(), histories)
        else emptyList()
        val candidates = (previous + assistantMedia).distinctBy { it.type to it.key }
        val referenced = candidates.filter { old ->
            old.type in referencedTypes && explicit.none { it.type == old.type } &&
                candidates.count { it.type == old.type } == 1
        }
            .map { it.copy(confidence = it.confidence.coerceAtMost(0.9f), evidence = text.take(120)) }
        val generic = if (explicit.isEmpty() && referencedTypes.isEmpty() && genericReference.containsMatchIn(text) && previous.size == 1)
            previous.map { it.copy(confidence = it.confidence.coerceAtMost(0.7f), evidence = text.take(120)) }
        else emptyList()
        val linked = (explicit + referenced + generic).distinctBy { it.type to it.key }
        // A new explicit subject replaces the old subject of the same type. Other types can remain
        // available for a typed follow-up, but are not linked to this message without evidence.
        val active = when {
            linked.isNotEmpty() -> (linked + previous.filter { old -> linked.none { it.type == old.type } })
                .distinctBy { it.type to it.key }.take(4)
            text.isBlank() -> previous
            else -> emptyList()
        }
        return EntityContextUpdate(active, linked)
    }

    private fun resolveAssistantMedia(answer: String, histories: List<HistoryItem>): List<ContextEntityRef> {
        if (answer.isBlank()) return emptyList()
        val matches = histories.flatMap { history ->
            (history.playlist.map { it.title } + history.mediaTitle)
                .filter { it.length >= 2 && it != "재생 중인 미디어 없음" && it in answer }
                .map { it to history.id }
        }.groupBy { ContextEntityRef.normalizedKey(it.first) }
        if (matches.size != 1) return emptyList()
        val hit = matches.values.single()
        val title = hit.first().first
        val historyId = hit.map { it.second }.distinct().singleOrNull()
        return listOf(ContextEntityRef.of(ContextEntityType.MEDIA, title, historyId,
            confidence = 0.85f, evidence = answer.take(120)))
    }

    private fun explicit(text: String, histories: List<HistoryItem>): List<ContextEntityRef> = buildList {
        val candidates = histories.flatMap { history -> buildList {
            history.playlist.forEach { media ->
                if (media.title.length >= 2) add(ContextEntityRef.of(ContextEntityType.MEDIA, media.title, history.id))
                if (media.artist.length >= 2) add(ContextEntityRef.of(ContextEntityType.MEDIA, media.artist, history.id))
            }
            if (history.mediaTitle.length >= 2) add(ContextEntityRef.of(ContextEntityType.MEDIA, history.mediaTitle, history.id))
            if (history.locationAddress.length >= 2) add(ContextEntityRef.of(ContextEntityType.LOCATION, history.locationAddress, history.id))
        } }
        candidates.filter { it.label in text }.distinctBy { it.type to it.key }.forEach(::add)
        val weather = listOf("비", "눈", "더위", "추위", "폭염", "한파")
            .firstOrNull { token -> Regex("(^|[^가-힣])${Regex.escape(token)}(?=$|[^가-힣])").containsMatchIn(text) ||
                (token == "비" && "비가" in text) || (token == "눈" && "눈이" in text) }
        weather?.let { add(ContextEntityRef.of(ContextEntityType.WEATHER, it)) }
        Regex("([가-힣A-Za-z0-9]{2,20}(?:공원|역|동|카페))").findAll(text)
            .forEach { add(ContextEntityRef.of(ContextEntityType.LOCATION, it.value)) }
        Regex("([가-힣A-Za-z0-9]{2,20}(?:길|경로|코스))").findAll(text)
            .filterNot { it.value in setOf("그길", "그경로", "그코스") }
            .forEach { add(ContextEntityRef.of(ContextEntityType.ROUTE, it.value)) }
        Regex("[‘'\"]([^‘’'\"]{2,40})[’'\"]\\s*(?:노래|곡)").findAll(text)
            .forEach { add(ContextEntityRef.of(ContextEntityType.MEDIA, it.groupValues[1])) }
    }.distinctBy { it.type to it.key }.take(4)
}
