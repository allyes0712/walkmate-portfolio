package com.example.chatagent.capability.music.metadata

/** Orders storefront fallbacks by the script used in the track title. */
internal fun itunesCountryOrder(title: String): List<String> {
    return when {
        title.anyCodePoint(::isKana) ->
            listOf("KR", "JP", "US")

        title.anyCodePoint(::isHan) ->
            listOf("KR", "JP", "CN")

        else ->
            listOf("KR", "JP", "CN", "US")
    }
}

private fun isKana(codePoint: Int): Boolean =
    codePoint in 0x3040..0x30FF || codePoint in 0x31F0..0x31FF ||
        codePoint in 0xFF66..0xFF9D || codePoint in 0x1B000..0x1B16F

private fun isHan(codePoint: Int): Boolean =
    codePoint in 0x3400..0x4DBF || codePoint in 0x4E00..0x9FFF ||
        codePoint in 0xF900..0xFAFF || codePoint in 0x20000..0x2FA1F ||
        codePoint in 0x30000..0x323AF

private fun String.anyCodePoint(predicate: (Int) -> Boolean): Boolean {
    var offset = 0
    while (offset < length) {
        val codePoint = Character.codePointAt(this, offset)
        if (predicate(codePoint)) return true
        offset += Character.charCount(codePoint)
    }
    return false
}
