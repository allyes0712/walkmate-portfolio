package com.example.chatagent.capability.music

import com.example.chatagent.capability.music.metadata.itunesCountryOrder
import org.junit.Assert.assertEquals
import org.junit.Test

class ItunesCountryOrderTest {
    @Test fun `Japanese kana including half width selects Japan after Korea`() {
        assertEquals(listOf("KR", "JP", "US"), itunesCountryOrder("夜に駆ける"))
        assertEquals(listOf("KR", "JP", "US"), itunesCountryOrder("ｱｲﾄﾞﾙ"))
    }

    @Test fun `Han title searches Korea Japan China in order`() {
        assertEquals(listOf("KR", "JP", "CN"), itunesCountryOrder("晴天"))
        assertEquals(listOf("KR", "JP", "CN"), itunesCountryOrder("花"))
        assertEquals(listOf("KR", "JP", "CN"), itunesCountryOrder("𠀀"))
    }

    @Test fun `English and Korean titles keep full country order`() {
        assertEquals(listOf("KR", "JP", "CN", "US"), itunesCountryOrder("Lemon"))
        assertEquals(listOf("KR", "JP", "CN", "US"), itunesCountryOrder("Hello"))
        assertEquals(listOf("KR", "JP", "CN", "US"), itunesCountryOrder("밤편지"))
    }
}
