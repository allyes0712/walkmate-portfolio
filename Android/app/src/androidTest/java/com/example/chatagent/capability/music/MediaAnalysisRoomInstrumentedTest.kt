package com.example.chatagent.capability.music

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.chatagent.platform.database.AppDatabase
import com.example.chatagent.capability.music.data.db.MediaAnalysisRunEntity
import com.example.chatagent.capability.music.data.db.MediaAnalysisScoreEntity
import com.example.chatagent.capability.music.data.db.MediaTrackEntity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MediaAnalysisRoomInstrumentedTest {
    private lateinit var database: AppDatabase

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun updatingTrackWithUpsertPreservesRawAnalysisChildren() {
        val dao = database.mediaAnalysisDao()
        dao.upsertTrack(track(title = "Before", analysisCount = 0))
        dao.upsertAnalysis(
            MediaAnalysisRunEntity("analysis-1", "track-1", 10L, 0L, "MANUAL", null, 10f, 5L, 1)
        )
        dao.upsertScores(
            listOf(MediaAnalysisScoreEntity("analysis-1", "SOUND", 0, "Music", 0.9f))
        )

        dao.upsertTrack(track(title = "After", analysisCount = 1))

        assertEquals("After", dao.findTrack("track-1").title)
        assertEquals(1, dao.findAnalyses("track-1").size)
        assertEquals(1, dao.findScores("analysis-1").size)
    }

    @Test
    fun deletingTrackCascadesRawAnalysisChildren() {
        val dao = database.mediaAnalysisDao()
        dao.upsertTrack(track(title = "Track", analysisCount = 1))
        dao.upsertAnalysis(
            MediaAnalysisRunEntity("analysis-1", "track-1", 10L, 0L, "MANUAL", null, 10f, 5L, 1)
        )
        dao.upsertScores(
            listOf(MediaAnalysisScoreEntity("analysis-1", "MOOD", 271, "Happy music", 0.7f))
        )

        assertEquals(1, dao.deleteTrack("track-1"))

        assertTrue(dao.findAnalyses("track-1").isEmpty())
        assertTrue(dao.findScores("analysis-1").isEmpty())
    }

    private fun track(title: String, analysisCount: Int) = MediaTrackEntity(
        "track-1",
        "title|artist",
        "player.package",
        "Player",
        title,
        "Artist",
        "Album",
        "",
        null,
        null,
        180_000L,
        "",
        "",
        "",
        "",
        1L,
        1L,
        1,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        0,
        null,
        null,
        null,
        "EMPTY",
        analysisCount
    )
}
