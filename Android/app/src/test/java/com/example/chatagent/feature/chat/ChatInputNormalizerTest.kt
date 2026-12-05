package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.application.ChatInputNormalizer
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatInputNormalizerTest {
    @Test
    fun `compatibility jamo are composed for model input`() {
        assertEquals("지난 4일간", ChatInputNormalizer.forModel("ㅈㅣ난 4일간"))
    }

    @Test
    fun `chat laughter remains separate`() {
        assertEquals("하이ㅋㅋ", ChatInputNormalizer.forModel("하이ㅋㅋ"))
        assertEquals("하이ㅋㅋ", ChatInputNormalizer.forModel("ㅎㅏㅇㅣㅋㅋ"))
    }
}
