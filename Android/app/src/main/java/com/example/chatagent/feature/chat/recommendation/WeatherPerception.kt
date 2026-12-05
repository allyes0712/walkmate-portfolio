package com.example.chatagent.feature.chat.recommendation

import com.example.chatagent.feature.memory.domain.ConversationFieldRecordSnapshot
import com.example.chatagent.feature.history.domain.HistoryItem
import kotlin.math.abs

data class WeatherPerception(
    val temperatureC: Float,
    val feeling: String,
    val expression: String,
    val observedAt: Long,
    val historyId: String?,
    val temperatureSource: String,
    val mentionsOutfit: Boolean = false
)

/** Pair a user's weather feeling with an explicit temperature or the linked History reading. */
object WeatherPerceptionSelector {
    private val explicitTemperature = Regex("(-?\\d{1,2}(?:\\.\\d+)?)\\s*(?:°\\s*C|℃|도)", RegexOption.IGNORE_CASE)
    private const val TEMPERATURE_WINDOW = 5f

    // 기온이 명시된 프로필과 착용 경험에 같은 허용 범위를 사용한다.
    fun matchesOutfitTemperature(text: String, current: Float?, linked: Float? = null): Boolean {
        val stated = explicitTemperature.findAll(text).map { it.groupValues[1].toFloat() }.toList()
        val temperatures = stated.ifEmpty { listOfNotNull(linked) }
        return temperatures.all { current != null && abs(it - current) <= TEMPERATURE_WINDOW }
    }

    // 과거형 체감과 착용 후 편안했다는 평가도 비슷한 기온의 옷차림 근거로 사용한다.
    private val sentenceBreak = Regex("[.!?](?:\\s|$)")
    private val cold = Regex("춥|추워|추웠|추위|쌀쌀|차갑")
    private val worn = Regex("입고|입었|입으니|입으면|입는|입은|착용|걸치|걸쳤|껴입")
    private val comfortable = Regex("딱(?:이|\\s*(?:좋|맞|적당))|적당했|적당하|적당해|적절했|적절하|편안했|편했")
    private val notComfortable = Regex("좋지\\s*않|맞지\\s*않|적당하지\\s*않|편하지\\s*않")
    private val hot = Regex("덥|더워|더웠|더위|후텁|무덥")
    private val notCold = Regex("안\\s*(?:춥|추워|추웠)|춥지\\s*않|추위가\\s*아니")
    private val notHot = Regex("안\\s*(?:덥|더워|더웠)|덥지\\s*않|더위가\\s*아니")

    fun select(records: List<ConversationFieldRecordSnapshot>, histories: List<HistoryItem>,
               context: RecommendationContext, domains: Set<RecommendationDomain>): List<WeatherPerception> {
        val current = context.temperature ?: return emptyList()
        if (domains.none { it == RecommendationDomain.ROUTE || it == RecommendationDomain.OUTFIT }) return emptyList()
        val byHistory = histories.associateBy { it.id }
        return records.asSequence().filter { it.field == "WEATHER" && it.sourceMessageCreatedAt <= context.checkedAt }
            .mapNotNull { record ->
                // 여러 경험이 한 발화에 있어도 다른 경험의 온도나 체감을 섞지 않는다.
                val evidence = record.sourceEvidence.trim().trimEnd('.', '!', '?')
                val scopedEvidence = evidence.takeUnless { sentenceBreak.containsMatchIn(it) }
                val words = listOfNotNull(record.expression, scopedEvidence, record.fieldValue).joinToString(" ")
                val mentionsOutfit = worn.containsMatchIn(words)
                val isCold = cold.containsMatchIn(words) && !notCold.containsMatchIn(words)
                val isHot = hot.containsMatchIn(words) && !notHot.containsMatchIn(words)
                val feeling = when {
                    isCold && !isHot -> "cold"
                    isHot && !isCold -> "hot"
                    !isCold && !isHot && mentionsOutfit && comfortable.containsMatchIn(words) &&
                        !notComfortable.containsMatchIn(words) -> "comfortable"
                    else -> return@mapNotNull null
                }
                val evidenceTemperature = explicitTemperature.findAll(scopedEvidence.orEmpty())
                    .map { it.groupValues[1] }.distinct().singleOrNull()
                val temperatureText = explicitTemperature.find(record.expression)?.groupValues?.get(1)
                    ?: explicitTemperature.find(record.fieldValue)?.groupValues?.get(1) ?: evidenceTemperature
                val explicit = temperatureText?.toFloatOrNull()
                    ?.takeIf { it in -40f..50f }
                val linked = record.linkedHistoryTemperatureC ?: record.historyId?.let(byHistory::get)?.temperature
                val temperature = explicit ?: linked ?: return@mapNotNull null
                if (abs(temperature - current) > TEMPERATURE_WINDOW) return@mapNotNull null
                val description = if (feeling == "comfortable" && scopedEvidence != null &&
                    comfortable.containsMatchIn(scopedEvidence) && worn.containsMatchIn(scopedEvidence)) {
                    scopedEvidence
                } else record.expression
                WeatherPerception(temperature, feeling, description,
                    record.sourceMessageCreatedAt, record.historyId,
                    if (explicit != null) "user_statement" else "linked_history", mentionsOutfit)
            }
            .distinctBy { it.temperatureC to it.expression }
            .sortedWith(compareBy<WeatherPerception> { abs(it.temperatureC - current) }
                .thenByDescending { it.mentionsOutfit }.thenByDescending { it.observedAt })
            .take(3).toList()
    }
}
