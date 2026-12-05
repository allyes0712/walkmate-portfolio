package com.example.chatagent.feature.history.presentation

import com.example.chatagent.feature.history.domain.HistoryItem

/** Remove only the app-generated weather decoration, not user-authored content. */
val HistoryItem.weatherDisplaySummary: String
    get() = weatherSummary.removePrefix(weatherEmoji).trimStart()
