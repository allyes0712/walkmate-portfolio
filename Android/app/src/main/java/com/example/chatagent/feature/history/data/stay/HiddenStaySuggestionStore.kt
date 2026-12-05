package com.example.chatagent.feature.history.data.stay

import android.content.Context
import com.example.chatagent.feature.history.domain.stay.HiddenStaySuggestion
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal object HiddenStaySuggestionCodec {
    fun encode(items: List<HiddenStaySuggestion>): String = JSONArray().apply {
        items.forEach { item -> put(JSONObject().apply {
            put("id", item.id); put("pointKeys", JSONArray(item.pointKeys.toList()))
            put("recordIds", JSONArray(item.recordIds.toList()))
            put("latitude", item.position.latitude); put("longitude", item.position.longitude)
            put("reason", item.reason); put("hiddenAt", item.hiddenAt)
        }) }
    }.toString()

    fun decode(json: String): List<HiddenStaySuggestion> {
        val array = JSONArray(json)
        fun strings(values: JSONArray) = (0 until values.length()).map { values.getString(it) }.toSet()
        return (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            HiddenStaySuggestion(item.getString("id"), strings(item.getJSONArray("pointKeys")),
                strings(item.getJSONArray("recordIds")), LatLng(item.getDouble("latitude"), item.getDouble("longitude")),
                item.getString("reason"), item.getLong("hiddenAt"))
        }
    }
}

class HiddenStaySuggestionStore private constructor(context: Context) {
    private val preferences = context.getSharedPreferences("hidden_stay_suggestions", Context.MODE_PRIVATE)
    private val writes = Mutex()
    private val state = MutableStateFlow(HiddenStaySuggestionCodec.decode(preferences.getString("items", "[]") ?: "[]"))
    val items = state.asStateFlow()

    suspend fun hide(item: HiddenStaySuggestion) = mutate { it + item }
    suspend fun restore(id: String) = mutate { it.filterNot { item -> item.id == id } }
    private suspend fun mutate(transform: (List<HiddenStaySuggestion>) -> List<HiddenStaySuggestion>) =
        withContext(Dispatchers.IO) {
            writes.withLock {
                val next = transform(state.value)
                check(preferences.edit().putString("items", HiddenStaySuggestionCodec.encode(next)).commit()) {
                    "숨긴 제안을 저장하지 못했습니다."
                }
                state.value = next
            }
        }

    companion object {
        @Volatile private var instance: HiddenStaySuggestionStore? = null
        fun getInstance(context: Context): HiddenStaySuggestionStore = instance ?: synchronized(this) {
            instance ?: HiddenStaySuggestionStore(context.applicationContext).also { instance = it }
        }
    }
}
