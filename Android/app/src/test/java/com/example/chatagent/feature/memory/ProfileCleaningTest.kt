package com.example.chatagent.feature.memory

import com.example.chatagent.capability.music.CapturedMedia
import com.example.chatagent.feature.memory.classification.ProfileCleaning
import com.example.chatagent.feature.memory.classification.ProfileGroup
import com.example.chatagent.feature.memory.classification.ProfileSource
import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import com.example.chatagent.feature.memory.data.db.MemoryTopicAssignmentEntity
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.domain.RouteSubRoute
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.runBlocking

class ProfileCleaningTest {
    private fun source(id: String, type: String, spokenAt: Long) = ProfileSource(
        AtomicClaimEntity(id, "message-$id", null, null, id, id, "topic", "[]", null, type, spokenAt),
        spokenAt
    )

    @Test fun retriesInvalidModelOutputBeforeLeavingAnExistingProfileUnchanged() = runBlocking {
        val claims = listOf(source("old", "current", 1).claim, source("new", "current", 2).claim)
        val assignments = claims.map { MemoryTopicAssignmentEntity(it.id, "WORK", "업무", "취업준비", "취업 준비", 1) }
        var calls = 0
        var saved = emptyList<com.example.chatagent.feature.memory.data.db.ProfileEntryEntity>()
        val report = ProfileCleaning.run(
            claims = claims,
            assignments = assignments,
            modelPath = "gemma.gguf",
            claimTime = { it.createdAt },
            historyForClaim = { null },
            predict = { prompt ->
                calls++
                if (calls == 2) assertTrue(prompt.contains("검증에 실패했습니다"))
                if (calls == 1)
                    """{"entries":[{"type":"current","subject":"취업 준비","statement":"바쁘다","source_claim_ids":["m1"],"conflict_with_claim_ids":[]}]}"""
                else
                    """{"entries":[{"type":"current","subject":"취업 준비","statement":"바빠서 산책을 못하고 있다","source_claim_ids":["m1","m2"],"conflict_with_claim_ids":[]}]}"""
            },
            replace = { _, entries -> saved = entries },
            onProgress = { _, _, _ -> },
            now = 2
        )
        assertEquals(2, calls)
        assertEquals(1, report.succeeded)
        assertEquals("[\"old\",\"new\"]", saved.single().sourceClaimIds)
    }

    @Test fun mergesEvidenceAndMarksExpiredCurrentForReview() {
        val now = 10 * ProfileCleaning.CURRENT_REVIEW_MS
        val group = ProfileGroup("health", "건강", "cold", "감기", listOf(
            source("a", "current", now - ProfileCleaning.CURRENT_REVIEW_MS - 1),
            source("b", "current", now - ProfileCleaning.CURRENT_REVIEW_MS - 2)
        ))
        val result = ProfileCleaning.parse(group,
            """{"entries":[{"type":"current","subject":"감기","statement":"감기가 오래가고 있다","source_claim_ids":["m1","m2"],"conflict_with_claim_ids":[]}]}""", now)
        assertEquals(1, result.size)
        assertEquals("stale", result.single().status)
        assertEquals("[\"a\",\"b\"]", result.single().sourceClaimIds)
    }

    @Test fun rejectsDroppedEvidenceAndWrongProfileType() {
        val group = ProfileGroup("food", "음식", "soup", "국밥", listOf(
            source("a", "preference", 1), source("b", "preference", 2)
        ))
        assertThrows(IllegalArgumentException::class.java) {
            ProfileCleaning.parse(group,
                """{"entries":[{"type":"preference","subject":"국밥","statement":"좋아한다","source_claim_ids":["m1"],"conflict_with_claim_ids":[]}]}""", 3)
        }
        assertThrows(IllegalArgumentException::class.java) {
            ProfileCleaning.parse(group,
                """{"entries":[{"type":"current","subject":"국밥","statement":"좋아한다","source_claim_ids":["m1","m2"],"conflict_with_claim_ids":[]}]}""", 3)
        }
    }

    @Test fun newerContradictoryStatementWinsWithoutDeletingOlderEvidence() {
        val group = ProfileGroup("location", "위치", "home", "거주", listOf(
            source("seoul", "current", 1), source("busan", "current", 2)
        ))
        val result = ProfileCleaning.parse(group, """{"entries":[
            {"type":"current","subject":"거주지","statement":"서울에 산다","source_claim_ids":["m1"],"conflict_with_claim_ids":["m2"]},
            {"type":"current","subject":"거주지","statement":"부산에 산다","source_claim_ids":["m2"],"conflict_with_claim_ids":["m1"]}
        ]}""", 3)
        assertEquals(2, result.size)
        assertEquals(2, result.map { it.id }.toSet().size)
        assertEquals(listOf("superseded", "active"), result.map { it.status })
        assertEquals(listOf("[\"seoul\"]", "[\"busan\"]"), result.map { it.sourceClaimIds })
    }

    @Test fun equalTimestampLeavesContradictionUnresolved() {
        val group = ProfileGroup("location", "위치", "home", "거주", listOf(
            source("seoul", "current", 2), source("busan", "current", 2)
        ))
        val result = ProfileCleaning.parse(group, """{"entries":[
            {"type":"current","subject":"거주지","statement":"서울에 산다","source_claim_ids":["m1"],"conflict_with_claim_ids":["m2"]},
            {"type":"current","subject":"거주지","statement":"부산에 산다","source_claim_ids":["m2"],"conflict_with_claim_ids":["m1"]}
        ]}""", 3)
        assertEquals(listOf("conflict", "conflict"), result.map { it.status })
    }

    @Test fun promptUsesShortRefsAndRejectsInventedId() {
        val group = ProfileGroup("health", "건강", "cold", "감기", listOf(source("long-claim-id", "current", 1)))
        val prompt = ProfileCleaning.prompt(group, "gemma.gguf")
        assertTrue(prompt.contains("\"id\":\"m1\""))
        val error = assertThrows(IllegalArgumentException::class.java) {
            ProfileCleaning.parse(group,
                """{"entries":[{"type":"current","subject":"감기","statement":"감기","source_claim_ids":["m2"],"conflict_with_claim_ids":[]}]}""", 2)
        }
        assertTrue(error.message.orEmpty().contains("m2"))
        assertTrue(error.message.orEmpty().contains("m1"))
    }

    @Test fun profilePromptIncludesOnlyRelevantLinkedHistoryFields() {
        val history = HistoryItem(id = "walk", weather = "맑음", temperature = 19.4f,
            locationAddress = "서울숲", playlist = listOf(CapturedMedia(title = "노래 A", artist = "가수 A")))
        val claim = AtomicClaimEntity("weather", "message-weather", "walk", null,
            "시원한 날씨가 좋다", "시원해서 좋다", "시원한 날씨", "[\"WEATHER\"]",
            "positive", "preference", 1L)
        val prompt = ProfileCleaning.prompt(ProfileGroup("WEATHER", "날씨", "cool", "시원함",
            listOf(ProfileSource(claim, 1L, history))), "gemma.gguf")

        assertTrue(prompt.contains("19.4"))
        assertTrue(prompt.contains("temperature_c"))
        assertTrue(!prompt.contains("노래 A"))
        assertTrue(!prompt.contains("서울숲"))
    }

    @Test fun topicFieldSuppliesLinkedTargetEvenWhenExtractionFieldTagWasMissing() {
        // 프롬프트 예문에도 나오는 19.4 대신 이 기록에만 있는 실제 관측값을 확인한다.
        val history = HistoryItem(id = "walk", weather = "구름많음", temperature = 17.25f,
            playlist = listOf(CapturedMedia(title = "Odd", artist = "가수 A")))
        val weatherClaim = AtomicClaimEntity("weather", "message-weather", "walk", null,
            "시원한 날씨가 좋다", "시원해서 좋다", "시원한 날씨", "[]",
            "positive", "preference", 1L)
        val weatherPrompt = ProfileCleaning.prompt(ProfileGroup("WEATHER", "날씨", "cool", "시원함",
            listOf(ProfileSource(weatherClaim, 1L, history))), "gemma.gguf")
        assertTrue(weatherPrompt.contains("\"temperature_c\":17.25"))
        assertTrue(!weatherPrompt.contains("Odd"))

        val mediaClaim = AtomicClaimEntity("media", "message-media", "walk", null,
            "Odd를 좋아한다", "Odd가 좋아", "Odd", "[]",
            "positive", "preference", 2L)
        val mediaPrompt = ProfileCleaning.prompt(ProfileGroup("MEDIA", "음악", "odd", "Odd",
            listOf(ProfileSource(mediaClaim, 2L, history))), "gemma.gguf")
        assertTrue(mediaPrompt.contains("Odd"))
        assertTrue(mediaPrompt.contains("가수 A"))
        assertTrue(!mediaPrompt.contains("\"temperature_c\":17.25"))
    }

    @Test fun profilePromptUsesIdentifiedSongAndRouteSummaryWithoutCoordinates() {
        val history = HistoryItem(id = "walk", playlist = listOf(
            CapturedMedia(title = "노래 A", artist = "가수 A"),
            CapturedMedia(title = "노래 B", artist = "가수 B")),
            routePoints = listOf(LatLng(37.1, 127.1), LatLng(37.2, 127.2)),
            walkDistanceMeters = 1200f,
            subRoutes = listOf(RouteSubRoute("slow", 0.0, 1.0, 1L, 2L, 1, 0)))
        val mediaClaim = AtomicClaimEntity("media", "message-media", "walk", null,
            "노래 B가 좋다", "노래 B가 좋아", "노래 B", "[\"MEDIA\"]",
            "positive", "preference", 1L)
        val routeClaim = AtomicClaimEntity("route", "message-route", "walk", null,
            "이 경로가 좋다", "이 길이 좋아", "경로", "[\"ROUTE\"]",
            "positive", "preference", 2L)
        val prompt = ProfileCleaning.prompt(ProfileGroup("ROUTE", "경로", "walk", "산책길",
            listOf(ProfileSource(mediaClaim, 1L, history), ProfileSource(routeClaim, 2L, history))), "gemma.gguf")

        assertTrue(prompt.contains("노래 B"))
        assertTrue(!prompt.contains("노래 A"))
        assertTrue(prompt.contains("distance_m"))
        assertTrue(prompt.contains("speed_regimes"))
        assertTrue(!prompt.contains("37.1"))
    }

    @Test fun explicitCheeseDislikeConflictsWithEarlierCheeseLikeEvenWhenModelMissesIt() {
        val group = ProfileGroup("FOOD", "음식", "치즈", "치즈", listOf(
            ProfileSource(AtomicClaimEntity("like", "message-like", null, null,
                "좋아하는 소시지와 치즈를 샀다.", "내가 좋아하는 소시지랑 치즈 사옴",
                "치즈", "[]", null, "preference", 1L), 1L),
            ProfileSource(AtomicClaimEntity("dislike", "message-dislike", null, null,
                "치즈가 싫다.", "난 치즈가 싫어", "치즈", "[]", null, "preference", 2L), 2L)
        ))
        val result = ProfileCleaning.parse(group, """{"entries":[
            {"type":"preference","subject":"소시지와 치즈","statement":"좋아하는 소시지와 치즈를 샀다","source_claim_ids":["m1"],"conflict_with_claim_ids":[]},
            {"type":"preference","subject":"치즈","statement":"치즈가 싫다","source_claim_ids":["m2"],"conflict_with_claim_ids":[]}
        ]}""", 3)
        assertEquals(listOf("superseded", "active"), result.map { it.status })
    }
}
