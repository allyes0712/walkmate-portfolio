package com.example.chatagent.feature.walking.application

import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.walking.domain.DailyFindColor
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class TodayColorFindCompletionTest {
    private val zone = ZoneId.of("Asia/Seoul")
    private val today = LocalDate.of(2026, 9, 15)
    private val color = DailyFindColor("파란색", "#397FE7")

    private fun walk(date: LocalDate, hex: String = color.hex, matched: Boolean? = true) = HistoryItem(
        timestamp = date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(),
        isWalkRecord = true,
        photoPath = "/cache/photo.jpg",
        colorFindTargetHex = hex,
        colorFindMatched = matched
    )

    @Test fun savedSuccessForTodayAppearsOnHome() {
        assertTrue(wasTodayColorFound(color, listOf(walk(today)), today, zone))
    }

    @Test fun oldOrDifferentColorSuccessDoesNotCompleteToday() {
        assertFalse(wasTodayColorFound(color, listOf(walk(today.minusDays(1))), today, zone))
        assertFalse(wasTodayColorFound(color, listOf(walk(today, "#F05A69")), today, zone))
        assertFalse(wasTodayColorFound(color, listOf(walk(today, matched = false)), today, zone))
    }

    @Test fun deletingLastSuccessPhotoRestoresUnfinishedState() {
        val success = walk(today)
        val withoutPhoto = success.copy(
            photoPath = null,
            colorFindTargetHex = null,
            colorFindMatched = null
        )
        assertTrue(wasTodayColorFound(color, listOf(success), today, zone))
        assertFalse(wasTodayColorFound(color, listOf(withoutPhoto), today, zone))
        assertFalse(wasTodayColorFound(color, listOf(success.copy(photoPath = "")), today, zone))
    }

    @Test fun anotherSuccessPhotoKeepsTodayComplete() {
        val deletedPhoto = walk(today).copy(photoPath = null, colorFindMatched = null)
        assertTrue(wasTodayColorFound(color, listOf(deletedPhoto, walk(today)), today, zone))
    }

    @Test fun savedPhotoWithUnmatchedColorCanBeExplained() {
        assertFalse(todayColorPhotoResult(color, listOf(walk(today, matched = false)), today, zone)!!)
        assertTrue(todayColorPhotoResult(color, listOf(walk(today)), today, zone)!!)
        assertTrue(todayColorPhotoResult(color, listOf(walk(today.minusDays(1), matched = false)), today, zone) == null)
    }

    @Test fun rechecksUnclassifiedPhotosAndOldSuccessesButNotOtherDaysOrColors() {
        val unclassified = walk(today).copy(colorFindTargetHex = null, colorFindMatched = null)
        val success = walk(today)
        val candidates = todayColorPhotosToCheck(
            listOf(unclassified, success,
                unclassified.copy(timestamp = walk(today.minusDays(1)).timestamp),
                unclassified.copy(photoPath = null), walk(today, "#F05A69"),
                walk(today, matched = false)),
            color, today, zone
        )
        assertTrue(candidates == listOf(unclassified, success))
    }
}
