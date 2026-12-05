package com.example.chatagent.feature.chat.recommendation

import com.example.chatagent.capability.character.domain.CharacterMessages

import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.memory.domain.ConversationFieldRecordSnapshot

enum class RecommendationDomain { ROUTE, MUSIC, OUTFIT }

data class RecommendationAnswer(val text: String, val historyId: String? = null, val songs: List<RecommendedSong> = emptyList())

/** Each domain works independently; only route recommendations change the active walk. */
object RecommendationService {
    fun domains(values: List<String>): Set<RecommendationDomain> = values.mapNotNull { value ->
        RecommendationDomain.entries.firstOrNull { it.name == value }
    }.toSet()

    fun clarification(values: List<String>, messages: CharacterMessages = CharacterMessages.DEFAULT): String? = when {
        values.isEmpty() -> messages.recommendation.clarifyDomain
        values.any { value -> RecommendationDomain.entries.none { it.name == value } } ->
            messages.recommendation.unsupportedDomain
        else -> null
    }

    fun build(
        domains: Set<RecommendationDomain>, records: List<HistoryItem>, music: List<MusicObservation>,
        context: RecommendationContext, route: WalkRecommendation? = null, memories: List<String> = emptyList(),
        profile: RecommendationProfile = RecommendationProfile(),
        alternative: Boolean = false,
        messages: CharacterMessages = CharacterMessages.DEFAULT,
        fieldRecords: List<ConversationFieldRecordSnapshot> = emptyList(),
        outfitExperiences: List<WeatherPerception> = emptyList()
    ): RecommendationAnswer {
        val sections = mutableListOf<String>()
        var selectedSongs = emptyList<RecommendedSong>()
        if (RecommendationDomain.ROUTE in domains) {
            sections += WalkRecommendationFormatter.format(route, context, memories, includeMusic = false, includeOutfit = false,
                messages = messages, noRouteMessage = if (alternative) messages.recommendation.noAlternativeRoute else messages.recommendation.noRoute)
        }
        if (RecommendationDomain.MUSIC in domains) {
            val songs = route?.songs ?: WalkRecommendationPlanner.recommendSongs(records, music, context,
                messages = messages, fieldRecords = fieldRecords)
            selectedSongs = songs
            val conditions = if (context.temperature != null) {
                messages.recommendation.currentWeather(context.weather.orEmpty(), context.temperature)
            } else messages.recommendation.weatherUnavailableForMusic
            sections += if (songs.isEmpty()) {
                if (alternative) messages.recommendation.noAlternativeSongs else messages.recommendation.noSongs
            }
            else messages.recommendation.songList(conditions) + songs.joinToString("\n") {
                "• ${it.title}${if (it.artist.isBlank()) "" else " — ${it.artist}"}\n  ${it.reason}"
            }
        }
        if (RecommendationDomain.OUTFIT in domains) sections += outfit(context, messages, outfitExperiences)
        // 옷차림 단독 답변에는 아래 조언에 쓰인 경험만 보여 준다.
        if (domains != setOf(RecommendationDomain.OUTFIT) && (profile.current.isNotEmpty() || profile.preferences.isNotEmpty())) {
            sections += buildString {
                append(messages.recommendation.profileHeading)
                profile.current.forEach { append(messages.recommendation.currentProfile(it.statement)) }
                profile.preferences.forEach { append(messages.recommendation.relatedPreference(it.statement)) }
            }
        }
        return RecommendationAnswer(sections.joinToString("\n\n"), route?.history?.id, selectedSongs)
    }

    // 경험에 실제 등장한 착용 대상을 재사용한다. 특정 옷 이름을 추천 규칙에 넣지 않는다.
    private val wornItem = Regex("""((?:(?:얇은|두꺼운|긴|짧은|기모|경량)\s+)*[가-힣A-Za-z0-9-]+?)(?:[을를]|만|\s+한\s*(?:장|벌|겹)(?:만|을)?)\s*입""")

    private fun degrees(value: Float) =
        if (value == value.toInt().toFloat()) value.toInt().toString() else value.toString()

    private fun outfit(context: RecommendationContext, messages: CharacterMessages, experiences: List<WeatherPerception>): String {
        val temperature = context.temperature
            ?: return messages.outfit.unknownTemperature
        val clothes = when {
            temperature < 5 -> messages.outfit.cold
            temperature < 15 -> messages.outfit.cool
            temperature >= 28 -> messages.outfit.hot
            else -> messages.outfit.mild
        }
        val rain = if (context.weather?.let { "비" in it || "눈" in it } == true)
            messages.outfit.rain else ""
        // 가장 가까운 기온의 불편했던 옷차림과 잘 맞았던 옷차림을 각각 한 번만 비교한다.
        val previous = experiences.firstOrNull { it.feeling in setOf("cold", "hot") }
        val comfortable = experiences.firstOrNull { it.feeling == "comfortable" }
        val previousItem = previous?.let { wornItem.find(it.expression)?.groupValues?.get(1) }
        val goodItem = comfortable?.let { wornItem.find(it.expression)?.groupValues?.get(1) }
        if (previousItem != null && goodItem != null && previousItem != goodItem) {
            val feeling = if (previous.feeling == "cold") "추웠고" else "더웠고"
            val change = if (previous.feeling == "cold") "따뜻하게" else "가볍게"
            val particle = if ((goodItem.last().code - '가'.code) % 28 == 0) "를" else "을"
            val weather = context.weather?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
            return "현재 ${degrees(temperature)}도$weather\n\n" +
                "지난번 ${degrees(previous.temperatureC)}도에 ${previousItem}만 입었을 땐 $feeling, " +
                "${degrees(comfortable.temperatureC)}도에 ${goodItem}${particle} 입었을 땐 딱 좋았지. " +
                "오늘도 ${previousItem}보다 $change ${goodItem}${particle} 입고 걸어 봐.$rain"
        }
        val advice = buildList {
            previous?.let {
                val change = if (it.feeling == "cold") "그때보다 따뜻하게 한 겹 더 입어 봐." else "그때보다 가볍게 입어 봐."
                add("지난 산책 기록에 ‘${it.expression.trimEnd('.')}’라고 남겼어. $change")
            }
            comfortable?.let {
                add("‘${it.expression.trimEnd('.')}’라는 기록도 있어. 오늘은 그때 편했던 옷차림을 기준으로 맞춰 봐.")
            }
        }.joinToString("\n\n")
        return messages.outfit.answer(context.weather.orEmpty(), temperature, advice.ifEmpty { clothes }, rain)
    }
}
