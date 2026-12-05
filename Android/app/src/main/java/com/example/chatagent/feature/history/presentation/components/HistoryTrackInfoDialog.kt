package com.example.chatagent.feature.history.presentation.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.chatagent.capability.music.CapturedMedia
import com.example.chatagent.capability.music.data.YamnetTrackSession
import kotlinx.coroutines.CancellationException
import java.text.DateFormat
import java.util.Date
import java.util.Locale

val LocalHistoryTrackLookup = staticCompositionLocalOf<com.example.chatagent.feature.history.data.HistoryTrackLookup> {
    error("HistoryTrackLookup must be provided by the application")
}

@Composable
internal fun TrackInfoButton(track: CapturedMedia, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(Icons.Default.Info, contentDescription = "${track.title} 저장 정보 조회")
    }
}

@Composable
internal fun HistoryTrackInfoDialog(historyId: String, track: CapturedMedia, onDismiss: () -> Unit) {
    val lookup = LocalHistoryTrackLookup.current
    var saved by remember { mutableStateOf<YamnetTrackSession?>(null) }
    var status by remember { mutableStateOf("저장 정보를 조회하고 있습니다…") }
    var loading by remember { mutableStateOf(true) }
    var refresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(historyId, track, refresh) {
        loading = true
        saved = null
        try {
            val matches = lookup.find(historyId, track)
            saved = matches.singleOrNull()
            status = when {
                matches.isEmpty() -> "History에는 기록되어 있지만 연결된 음악 DB 정보를 찾지 못했습니다."
                matches.size > 1 -> "일치 후보가 여러 개여서 저장 결과를 확정할 수 없습니다."
                else -> "음악 DB 저장 확인됨"
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            status = "저장 정보를 불러오지 못했습니다. 다시 조회해주세요."
        } finally {
            loading = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("곡 저장 정보") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(saved?.title ?: track.title)
                Text("아티스트: ${(saved?.artist ?: track.artist).ifBlank { "정보 없음" }}")
                Text("앨범: ${(saved?.album ?: track.album).ifBlank { "정보 없음" }}")
                Text("앨범아트: ${if ((saved?.artworkUrl ?: track.artworkUrl).isBlank()) "미저장" else "주소 저장됨"}")
                Text("iTunes ID: ${(saved?.externalTrackId ?: track.externalTrackId)?.toString() ?: "없음"}")
                Text("이 기록의 재생 횟수: ${track.playCount.coerceAtLeast(1)}회")
                if (loading) {
                    CircularProgressIndicator()
                } else {
                    Text(status)
                    saved?.let { item ->
                        Text("아래 분석은 같은 곡에 누적 저장된 결과입니다.")
                        Text("SoundClass·Mood 분석: ${item.analyses.size}회 저장")
                        Text("BPM 측정: ${item.tempoMeasurements.size}회 저장")
                        Text("평균 BPM: ${item.aggregate.bpm.averageBpm?.let { String.format(Locale.KOREA, "%.1f", it) } ?: "저장된 결과 없음"}")
                        item.aggregate.bpm.pendingOutlierBpm?.let { Text("확인 대기 중인 BPM 이상값: $it") }
                        item.analyses.maxOfOrNull { it.analyzedAtEpochMs }?.let {
                            Text("최근 분석 저장: ${DateFormat.getDateTimeInstance().format(Date(it))}")
                        }
                        Text("SoundClass")
                        if (item.aggregate.soundClasses.isEmpty()) Text("저장된 결과 없음")
                        item.aggregate.soundClasses.forEach {
                            Text("${it.label}: ${String.format(Locale.KOREA, "%.1f%%", it.averageScore * 100)}")
                        }
                        Text("Mood")
                        if (item.aggregate.moods.isEmpty()) Text("저장된 결과 없음")
                        item.aggregate.moods.forEach {
                            Text("${it.label}: ${String.format(Locale.KOREA, "%.1f%%", it.averageScore * 100)}")
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("닫기") } },
        dismissButton = {
            TextButton(onClick = { refresh++ }, enabled = !loading) { Text("새로고침") }
        }
    )
}
