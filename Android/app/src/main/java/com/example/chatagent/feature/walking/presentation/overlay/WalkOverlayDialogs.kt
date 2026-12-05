package com.example.chatagent.feature.walking.presentation.overlay

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable

@Composable
internal fun WalkOverlayDialogs(
    needsResumeConfirmation: Boolean,
    actions: WalkOverlaySessionActions
) {
    if (needsResumeConfirmation) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("이전 산책을 복구했어요") },
            text = { Text("마지막으로 저장된 경로와 기록을 불러왔습니다. 앱이 꺼져 있던 시간은 산책 시간에 포함되지 않습니다.") },
            confirmButton = {
                Button(
                    enabled = !actions.isPreparingWalk,
                    onClick = actions.resumeRecoveredWalk
                ) { Text("이어서 기록") }
            },
            dismissButton = {
                TextButton(
                    enabled = !actions.isPreparingWalk,
                    onClick = actions.saveRecoveredWalk
                ) { Text("저장하고 종료") }
            }
        )
    }

    if (actions.showMediaPermissionDialog) {
        AlertDialog(
            onDismissRequest = actions.dismissMediaPermissionDialog,
            icon = { Icon(Icons.Default.MusicNote, contentDescription = null) },
            title = { Text("재생 음악 기록 권한") },
            text = { Text("산책 중 재생되는 음악의 제목과 아티스트를 기록하려면 알림 접근 허용이 필요합니다.") },
            confirmButton = {
                Button(onClick = actions.openMediaPermissionSettings) { Text("설정으로 이동") }
            },
            dismissButton = {
                TextButton(onClick = actions.startWithoutMusic) { Text("음악 없이 시작") }
            }
        )
    }
}
