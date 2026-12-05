package com.example.chatagent.feature.chat.application

import java.text.Normalizer

/** 모델/검색 입력용 정규화. 화면에는 사용자가 입력한 원문을 그대로 표시한다. */
internal object ChatInputNormalizer {
    fun forModel(text: String): String = buildString {
        Normalizer.normalize(text.trim(), Normalizer.Form.NFKC).forEach { char ->
            append(
                when (char) {
                    in '\u1100'..'\u1112' -> MODERN_LEADING_JAMO[char.code - 0x1100]
                    in '\u1161'..'\u1175' -> MODERN_VOWEL_JAMO[char.code - 0x1161]
                    else -> char
                }
            )
        }
    }

    // NFKC가 음절로 합치지 못하고 남긴 독립 자모는 채팅 표기(ㅋㅋ, ㅎㅎ 등)를
    // 바꾸지 않도록 다시 호환 자모로 돌린다.
    private const val MODERN_LEADING_JAMO = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ"
    private const val MODERN_VOWEL_JAMO = "ㅏㅐㅑㅒㅓㅔㅕㅖㅗㅘㅙㅚㅛㅜㅝㅞㅟㅠㅡㅢㅣ"
}
