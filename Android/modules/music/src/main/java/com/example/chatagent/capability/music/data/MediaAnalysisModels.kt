package com.example.chatagent.capability.music.data

import com.example.chatagent.capability.music.analysis.AnalysisTrigger
import com.example.chatagent.capability.music.analysis.AudioClassScore
import com.example.chatagent.capability.music.analysis.BpmMeasurement
import com.example.chatagent.capability.music.analysis.MoodAnalysisWindow
import com.example.chatagent.capability.music.analysis.TempoAnalysisStatus
import com.example.chatagent.capability.music.analysis.TrackAnalysisAggregate

data class YamnetStorageSummary(val trackSessionCount: Int, val analysisCount: Int)

data class TrackSessionOpenResult(
    val sessionId: String,
    val playbackCount: Int,
    val resumedUnfinishedSession: Boolean
)

data class YamnetSavedAnalysis(
    val id: String,
    val analyzedAtEpochMs: Long,
    val songElapsedMs: Long,
    val trigger: AnalysisTrigger,
    val moodWindow: MoodAnalysisWindow?,
    val analyzedSeconds: Float,
    val analysisTimeMs: Long,
    val segmentCount: Int,
    val topClasses: List<AudioClassScore>,
    val musicMoodScores: List<AudioClassScore>
)

data class YamnetTrackSession(
    val id: String,
    val sourcePackage: String,
    val sourceApp: String,
    val title: String,
    val artist: String,
    val album: String,
    val artworkUrl: String,
    val externalTrackId: Long?,
    val collectionId: Long?,
    val durationMs: Long?,
    val trackViewUrl: String,
    val previewUrl: String,
    val genre: String,
    val releaseDate: String,
    val startedAtEpochMs: Long,
    val lastStartedAtEpochMs: Long,
    val playbackCount: Int,
    val endedAtEpochMs: Long?,
    val endReason: String?,
    val tempoStatus: TempoAnalysisStatus?,
    val tempoBpm: Float?,
    val tempoConfidence: Float?,
    val tempoAnalyzedSeconds: Float?,
    val tempoMessage: String?,
    val tempoMeasurements: List<BpmMeasurement>,
    val aggregate: TrackAnalysisAggregate,
    val analyses: List<YamnetSavedAnalysis>
)
