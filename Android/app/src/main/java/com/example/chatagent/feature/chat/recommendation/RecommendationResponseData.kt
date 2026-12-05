package com.example.chatagent.feature.chat.recommendation

import com.example.chatagent.feature.memory.domain.ConversationFieldRecordSnapshot
import com.example.chatagent.feature.memory.profile.HistoryFieldTargetEvidence
import com.example.chatagent.feature.history.domain.HistoryItem
import org.json.JSONArray
import org.json.JSONObject

/** Only selected candidates and observed facts go to the response model. */
object RecommendationResponseData {
    fun build(
        request: String,
        domains: Set<RecommendationDomain>,
        context: RecommendationContext,
        route: WalkRecommendation?,
        songs: List<RecommendedSong>,
        memories: List<String>,
        profile: RecommendationProfile,
        weatherPerceptions: List<WeatherPerception>,
        linkedRouteFeedback: List<ConversationFieldRecordSnapshot>,
        feedbackAction: String,
        histories: List<HistoryItem> = emptyList()
    ): String = JSONObject().apply {
        val historiesById = histories.associateBy { it.id }
        put("user_request", request)
        put("domains", JSONArray(domains.map { it.name }))
        put("feedback_action", feedbackAction)
        put("current_conditions", JSONObject().apply {
            put("checked_at_ms", context.checkedAt)
            put("weather", context.weather ?: JSONObject.NULL)
            put("temperature_c", context.temperature ?: JSONObject.NULL)
            put("current_location_available", context.latitude != null && context.longitude != null)
        })
        put("selected_route", route?.let { chosen -> JSONObject().apply {
            put("history_id", chosen.history.id)
            put("recorded_at_ms", chosen.history.timestamp)
            put("location", chosen.history.locationAddress)
            put("distance_m", chosen.history.walkDistanceMeters.takeIf { it > 0 } ?: JSONObject.NULL)
            put("duration_s", chosen.history.walkDurationSeconds.takeIf { it > 0 } ?: JSONObject.NULL)
            put("distance_from_current_km", chosen.distanceKm ?: JSONObject.NULL)
            put("record_weather", chosen.history.weather ?: JSONObject.NULL)
            put("record_temperature_c", chosen.history.temperature ?: JSONObject.NULL)
            put("related_record_count", chosen.relatedHistoryIds.size)
            put("record_note", chosen.history.note.take(240))
            put("linked_memories", JSONArray(memories.map { it.take(240) }))
        } } ?: JSONObject.NULL)
        put("selected_songs", JSONArray(songs.map { song -> JSONObject().apply {
            put("title", song.title)
            put("artist", song.artist)
            put("selection_reason", song.reason)
        } }))
        put("profile", JSONObject().apply {
            put("current", JSONArray(profile.current.map { it.statement }))
            put("related_preferences", JSONArray(profile.preferences.map { it.statement }))
            put("history_fields", JSONObject().apply {
                profile.historyFields.forEach { (field, facts) ->
                    put(field, JSONArray(facts.map { fact -> JSONObject().apply {
                        put("expression", fact.expression.take(200))
                        put("field_value", fact.fieldValue.take(120))
                        put("sentiment", fact.sentiment ?: JSONObject.NULL)
                        put("has_history_data", fact.hasHistoryData)
                        put("observed_at_ms", fact.sourceMessageCreatedAt)
                        HistoryFieldTargetEvidence.forRecord(fact, historiesById[fact.historyId])?.let {
                            put("linked_target", it)
                        }
                    } }))
                }
            })
        })
        put("similar_temperature_feedback", JSONArray(weatherPerceptions.map { observation -> JSONObject().apply {
            put("temperature_c", observation.temperatureC)
            put("feeling", observation.feeling)
            put("user_expression", observation.expression)
            put("observed_at_ms", observation.observedAt)
            put("history_id", observation.historyId ?: JSONObject.NULL)
            put("temperature_source", observation.temperatureSource)
        } }))
        put("linked_route_feedback", JSONArray(linkedRouteFeedback.groupBy { it.id }.values.map { records -> JSONObject().apply {
            val record = records.first()
            put("statement_id", record.id)
            put("fields", JSONArray(records.map { it.field }.distinct()))
            put("history_ids", JSONArray(records.mapNotNull { it.historyId }.distinct()))
            put("user_expression", record.expression.take(240))
            put("field_values", JSONObject(records.associate { it.field to it.fieldValue.take(160) }))
            put("sentiment", record.sentiment ?: JSONObject.NULL)
            put("observed_at_ms", record.sourceMessageCreatedAt)
        } }))
    }.toString()
}
