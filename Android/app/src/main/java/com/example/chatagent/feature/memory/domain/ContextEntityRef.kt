package com.example.chatagent.feature.memory.domain

import java.text.Normalizer
import java.util.Locale

enum class ContextEntityType { MEDIA, WEATHER, LOCATION, ROUTE }

data class ContextEntityRef(
    val type: ContextEntityType,
    val key: String,
    val label: String,
    val historyId: String? = null,
    val confidence: Float = 1f,
    val evidence: String = ""
) {
    companion object {
        fun normalizedKey(label: String): String = Normalizer.normalize(label, Normalizer.Form.NFKC)
            .lowercase(Locale.KOREA).replace(Regex("[\\s_·.,!?-]+"), "").take(120)

        fun of(type: ContextEntityType, label: String, historyId: String? = null,
               confidence: Float = 1f, evidence: String = label): ContextEntityRef {
            val clean = label.trim().take(120)
            require(clean.isNotEmpty())
            return ContextEntityRef(type, normalizedKey(clean), clean, historyId, confidence, evidence.take(120))
        }
    }
}
