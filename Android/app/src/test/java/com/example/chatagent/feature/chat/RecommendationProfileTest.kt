package com.example.chatagent.feature.chat

import com.example.chatagent.feature.memory.data.db.ProfileEntryEntity
import com.example.chatagent.feature.memory.profile.ProfilePostProcessor
import com.example.chatagent.feature.chat.recommendation.RecommendationContext
import com.example.chatagent.feature.chat.recommendation.RecommendationDomain
import com.example.chatagent.feature.chat.recommendation.RecommendationProfileSelector
import com.example.chatagent.feature.chat.recommendation.RecommendationService
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecommendationProfileTest {
    private fun entry(id: String, l1: String, l2: String, type: String, status: String,
                      statement: String, at: Long) = ProfileEntryEntity(
        id, l1, l1, l2, l2, type, l2, statement, status, "[]", at, at
    )

    @Test fun recommendationUsesAllActiveCurrentAndOnlyRequestedDomainPreferences() {
        val now = ProfilePostProcessor.CURRENT_REVIEW_MS * 2
        val entries = listOf(
            entry("health", "HEALTH", "감기", "current", "active", "감기가 오래간다", now),
            entry("work", "WORK", "업무", "current", "active", "요즘 바쁘다", now - 1),
            entry("old", "HEALTH", "통증", "current", "active", "예전에 발이 아팠다", 0),
            entry("music", "MEDIA", "재즈", "preference", "active", "재즈를 좋아한다", now),
            entry("route", "ACTIVITY", "산책", "preference", "active", "긴 산책을 좋아한다", now),
            entry("food", "FOOD", "치즈", "preference", "active", "치즈를 좋아한다", now),
            entry("conflict", "MEDIA", "재즈", "preference", "conflict", "재즈를 싫어한다", now)
        )
        val profile = RecommendationProfileSelector.select(setOf(RecommendationDomain.MUSIC), entries, now)
        val text = RecommendationService.build(setOf(RecommendationDomain.MUSIC), emptyList(), emptyList(),
            RecommendationContext(now), profile = profile).text
        assertTrue(text.contains("감기가 오래간다"))
        assertTrue(text.contains("요즘 바쁘다"))
        assertTrue(text.contains("재즈를 좋아한다"))
        assertFalse(text.contains("예전에 발이 아팠다"))
        assertFalse(text.contains("긴 산책을 좋아한다"))
        assertFalse(text.contains("치즈를 좋아한다"))
        assertFalse(text.contains("재즈를 싫어한다"))
    }

    @Test fun outfitIncludesColdSensitivityEvenWhenItsTopicIsHealth() {
        val now = ProfilePostProcessor.CURRENT_REVIEW_MS * 2
        val entries = listOf(
            entry("cold", "HEALTH", "체질", "preference", "active", "추위를 많이 탄다", now),
            entry("food", "FOOD", "치즈", "preference", "active", "치즈를 좋아한다", now)
        )
        val outfit = RecommendationProfileSelector.select(setOf(RecommendationDomain.OUTFIT), entries, now)
        assertTrue(outfit.preferences.any { it.id == "cold" })
        assertFalse(outfit.preferences.any { it.id == "food" })
    }
}
