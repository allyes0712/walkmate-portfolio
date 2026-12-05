package com.example.chatagent.feature.history.data.storage

import com.example.chatagent.feature.history.domain.RouteMemo
import org.json.JSONArray
import org.json.JSONObject

/** Shared by Room and backup; malformed annotations fail rather than disappear. */
object RouteMemoJsonCodec {
    fun toJson(memos: List<RouteMemo>): JSONArray = JSONArray().apply {
        memos.forEach { memo -> put(JSONObject().apply {
            put("id", memo.id)
            put("latitude", memo.latitude)
            put("longitude", memo.longitude)
            put("text", memo.text)
            put("createdAt", memo.createdAt)
        }) }
    }

    fun encode(memos: List<RouteMemo>): String = toJson(memos).toString()

    fun decode(json: String?): List<RouteMemo> {
        if (json == null) return emptyList()
        val array = JSONArray(json)
        return (0 until array.length()).map { index ->
            val memo = array.getJSONObject(index)
            RouteMemo(memo.getString("id"), memo.getDouble("latitude"),
                memo.getDouble("longitude"), memo.getString("text"), memo.getLong("createdAt"))
        }.also { memos -> require(memos.map { it.id }.distinct().size == memos.size) }
    }
}
