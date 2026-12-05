package com.example.chatagent.feature.history.data.alias

import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale

/** Shared normalization for persisted address Aliases and incoming LOCATION evidence. */
object LocationAliasNormalizer {
    fun normalize(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFKC)
        .lowercase(Locale.KOREA)
        .replace(Regex("^대한민국"), "")
        .replace(Regex("[^0-9a-z가-힣]+"), "")

    fun stableId(type: String, normalizedText: String): String {
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest("$type:$normalizedText".toByteArray(Charsets.UTF_8))
        return bytes.take(12).joinToString("") { "%02x".format(it) }
    }
}
