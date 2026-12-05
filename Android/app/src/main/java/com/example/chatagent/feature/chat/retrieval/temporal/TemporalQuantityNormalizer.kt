package com.example.chatagent.feature.chat.retrieval.temporal

/** Numeric syntax only. Direction, temporal/non-temporal and mode remain model decisions. */
internal object TemporalQuantityNormalizer {
    const val COPY_AMOUNT = "__COPY_AMOUNT__"
    data class Quantity(val normalized: String, val amount: Int?, val status: String)

    private val ones = linkedMapOf("한" to 1, "하나" to 1, "두" to 2, "둘" to 2, "세" to 3, "셋" to 3,
        "네" to 4, "넷" to 4, "다섯" to 5, "여섯" to 6, "일곱" to 7, "여덟" to 8, "아홉" to 9)
    private val tens = linkedMapOf("열" to 10, "스물" to 20, "스무" to 20, "서른" to 30, "마흔" to 40,
        "쉰" to 50, "예순" to 60, "일흔" to 70, "여든" to 80, "아흔" to 90)
    private val native = linkedMapOf<String, Int>().apply {
        putAll(ones); putAll(tens)
        tens.forEach { (t, v) -> ones.forEach { (o, n) -> put(t + o, v + n) } }
    }
    private val sino = "영일이삼사오육칠팔구".mapIndexed { i, c -> c to i }.toMap() + ('공' to 0)
    private val powers = mapOf('십' to 10, '백' to 100, '천' to 1000)
    private val lexical = linkedMapOf("하루" to (1 to "일"), "이틀" to (2 to "일"), "사흘" to (3 to "일"),
        "나흘" to (4 to "일"), "닷새" to (5 to "일"), "엿새" to (6 to "일"), "이레" to (7 to "일"),
        "여드레" to (8 to "일"), "아흐레" to (9 to "일"), "열흘" to (10 to "일"), "일주일" to (1 to "주"))
    private const val UNITS = "(?:시간|개월|분|일|주|달|년|해)"
    private val pattern = Regex(
        "(?<digits>\\d+)\\s*(?<digitUnit>$UNITS)|" +
            "(?<![가-힣])(?<lexical>${lexical.keys.sortedByDescending { it.length }.joinToString("|")})|" +
            "(?<![가-힣\\d])(?<word>${native.keys.sortedByDescending { it.length }.joinToString("|")}|[영공일이삼사오육칠팔구십백천]+)\\s*(?<wordUnit>$UNITS)"
    )
    private val unsupported = Regex("\\d\\s*[.,:/~～-]\\s*\\d|[+-]\\d")

    fun normalize(text: String): Quantity {
        if (unsupported.containsMatchIn(text)) return Quantity(text, null, "unsupported_numeric_format")
        val matches = pattern.findAll(text).toList()
        if (matches.size != 1) return Quantity(text, null, if (matches.isEmpty()) "absent" else "multiple")
        val match = matches.single()
        val word = match.groups["lexical"]?.value
        val digits = match.groups["digits"]?.value
        val amount: Int?
        val unit: String
        when {
            word != null -> { amount = lexical.getValue(word).first; unit = lexical.getValue(word).second }
            digits != null -> {
                amount = digits.toIntOrNull()
                if (amount == null) return Quantity(text, null, "unsupported_numeric_format")
                unit = match.groups["digitUnit"]!!.value
            }
            else -> { amount = parseKorean(match.groups["word"]!!.value); unit = match.groups["wordUnit"]!!.value }
        }
        if (amount == null) return Quantity(text, null, "unparsed")
        return Quantity(text.replaceRange(match.range, "[NUM]$unit"), amount, "single")
    }

    private fun parseKorean(text: String): Int? {
        native[text]?.let { return it }
        if (text.length == 1) return sino[text.single()]
        if (text.none { it in powers }) return null
        var total = 0
        var digit: Int? = null
        var lastPower = 10000
        for (char in text) {
            when {
                char in sino -> { if (digit != null) return null; digit = sino.getValue(char) }
                char in powers -> {
                    val power = powers.getValue(char)
                    if (power >= lastPower) return null
                    total += (digit ?: 1) * power
                    digit = null; lastPower = power
                }
                else -> return null
            }
        }
        return total + (digit ?: 0)
    }
}
