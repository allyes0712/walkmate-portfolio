package com.example.chatagent.feature.settings.presentation

import android.app.Activity
import android.os.Process
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.chatagent.designsystem.components.AppCardDefaults
import com.example.chatagent.feature.history.data.backup.BackupManager

private enum class SettingsCategory(val title: String, val summary: String) {
    APPEARANCE("화면 꾸미기", "글꼴, 글씨 크기, 포인트 색상"),
    AI_MODEL("AI 모델", "모델 다운로드와 관리"),
    PERMISSIONS("권한", "기능별 접근 권한 확인"),
    GENERAL("일반 설정", "알림, 걸음 수, 화면 모드"),
    DATA("데이터와 백업", "저장 현황, 내보내기, 복원"),
    APP_INFO("앱 정보", "프로필, 버전")
}

@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel,
    chatViewModel: com.example.chatagent.feature.chat.presentation.ChatViewModel,
    bottomNavigationPadding: Dp = 0.dp,
    onOpenStatus: () -> Unit = {}
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsState()
    val dataStats = state.dataStats
    val isProcessing = state.isProcessing
    val processingMessage = state.processingMessage
    val pendingRestoreTarget = state.pendingRestoreTarget

    var notificationsEnabled by remember { mutableStateOf(true) }
    var selectedCategory by rememberSaveable { mutableStateOf<SettingsCategory?>(null) }
    val listState = remember(selectedCategory) { LazyListState() }

    BackHandler(selectedCategory != null && pendingRestoreTarget == null && !isProcessing && !state.restartRequired) {
        selectedCategory = null
    }

    LaunchedEffect(viewModel) { viewModel.refresh() }
    LaunchedEffect(state.notice) {
        state.notice?.let {
            viewModel.consumeNotice()
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
        }
    }
    LaunchedEffect(state.shareFile) {
        state.shareFile?.let {
            viewModel.consumeShare()
            runCatching { BackupManager.shareBackupZip(context, it) }
                .onFailure { Toast.makeText(context, "공유 앱을 열지 못했습니다.", Toast.LENGTH_LONG).show() }
        }
    }
    val openZipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.inspect(it.toString()) }
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(
            top = 24.dp,
            bottom = 24.dp + bottomNavigationPadding
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (selectedCategory == null) {
            item {
                Column {
                    Text("설정", style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Spacer(Modifier.height(8.dp))
                    Text("카테고리를 선택해 세부 설정을 확인하세요.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item {
                OutlinedButton(onClick = onOpenStatus,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("settingsStatus")) {
                    Text("상태 · Status")
                }
            }
            SettingsCategory.entries.forEach { category ->
                item(key = category.name) {
                    SettingsCategoryCard(category) { selectedCategory = category }
                }
            }
        } else {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { selectedCategory = null },
                        modifier = Modifier.size(48.dp).testTag("settingsCategoryBack")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "설정 목록으로 돌아가기")
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(selectedCategory?.title.orEmpty(), style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
        }

        if (selectedCategory == SettingsCategory.APPEARANCE) {
        item { FontSettingsCard() }

        item { AccentThemeSettingsCard() }
        }

        if (selectedCategory == SettingsCategory.AI_MODEL) {
        item { ModelSettingsCard(chatViewModel) }
        }

        if (selectedCategory == SettingsCategory.APP_INFO) {
        // 프로필 카드
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = AppCardDefaults.Shape,
                color = AppCardDefaults.color(),
                border = AppCardDefaults.border(),
                tonalElevation = 0.dp,
                shadowElevation = AppCardDefaults.Elevation
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Person,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(16.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "집사님",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "cat_agent@android.local",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                }
            }
        }
        }

        if (selectedCategory == SettingsCategory.PERMISSIONS) {
        item { PermissionCheckSection() }
        }

        if (selectedCategory == SettingsCategory.GENERAL) {
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = AppCardDefaults.Shape,
                color = AppCardDefaults.color(),
                border = AppCardDefaults.border(),
                tonalElevation = 0.dp,
                shadowElevation = AppCardDefaults.Elevation
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    SettingSwitchRow(
                        icon = Icons.Default.Notifications,
                        title = "알림",
                        subtitle = "리마인더 및 목표 달성 알림 받기",
                        checked = notificationsEnabled,
                        onCheckedChange = { notificationsEnabled = it }
                    )
                    HorizontalDivider(color = AppCardDefaults.color(inset = true))
                    DailyStepsSettingRow()
                    HorizontalDivider(color = AppCardDefaults.color(inset = true))
                    ThemeModeSettingRow()
                }
            }
        }
        }

        if (selectedCategory == SettingsCategory.DATA) {
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = AppCardDefaults.Shape,
                color = AppCardDefaults.color(),
                border = AppCardDefaults.border(),
                tonalElevation = 0.dp,
                shadowElevation = AppCardDefaults.Elevation
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    // 데이터 현황 요약
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.FolderZip,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "현재 저장된 데이터",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "기록 ${dataStats.recordCount}개 · 사진 ${dataStats.photoCount}장 (${dataStats.formattedSize})\n" +
                                    "앨범아트 ${dataStats.artworkCount}개 · 음악 분석 ${dataStats.analysisCount}회",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider(color = AppCardDefaults.color(inset = true))
                    Spacer(modifier = Modifier.height(12.dp))

                    // 1. 백업 내보내기 버튼
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .heightIn(min = 48.dp)
                            .clickable(enabled = !isProcessing) { viewModel.createBackup() }
                            .padding(vertical = 12.dp, horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.CloudUpload,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "데이터 백업 (ZIP으로 내보내기)",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "기록·사진·곡 분석·앨범아트·채팅·사용자 설정을 모두 보관합니다.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // 2. 복원하기 버튼
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .heightIn(min = 48.dp)
                            .clickable(enabled = !isProcessing) {
                                openZipLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream", "*/*"))
                            }
                            .padding(vertical = 12.dp, horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.CloudDownload,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "데이터 복원 (ZIP에서 가져오기)",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "전체 백업 ZIP 또는 기존 기록 백업 ZIP에서 복원",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline
                        )
                    }
                }
            }
        }
        }

        if (selectedCategory == SettingsCategory.APP_INFO) {
        // 앱 정보
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = AppCardDefaults.Shape,
                color = AppCardDefaults.color(),
                border = AppCardDefaults.border(),
                tonalElevation = 0.dp,
                shadowElevation = AppCardDefaults.Elevation
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Text(
                        text = "버전 정보",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "v1.0.0",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        }
    }

    // 복원 확인 다이얼로그
    pendingRestoreTarget?.let { (_, inspection) ->
        AlertDialog(
            onDismissRequest = {
                if (!isProcessing) viewModel.dismissRestore()
            },
            icon = {
                Icon(
                    imageVector = Icons.Default.CloudDownload,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(32.dp)
                )
            },
            title = {
                Text(
                    text = "백업 데이터 복원",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "선택한 백업 파일의 내용을 확인했습니다.",
                        style = MaterialTheme.typography.bodyMedium
                    )

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = AppCardDefaults.color(inset = true),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "• 백업 일시: ${inspection.backupDateString}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                text = "• 산책 기록: ${inspection.recordCount}개",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                text = "• 사진: ${inspection.photoCount}장 (${inspection.formattedFileSize})",
                                style = MaterialTheme.typography.bodySmall
                            )
                            if (inspection.isFullBackup) {
                                Text(
                                    text = "• 앨범아트: ${inspection.artworkCount}개 · 음악 분석: ${inspection.analysisCount}회",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    text = "• 전체 백업 v${inspection.version} · 채팅/AI 메모리와 사용자 설정 포함",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }

                    Text(
                        text = if (inspection.isFullBackup) {
                            "전체 백업은 현재 사용자 데이터를 완전히 교체합니다. 복원 준비 후 앱을 완전히 종료하고 다시 열어야 적용됩니다."
                        } else {
                            "기존 기록을 어떻게 처리할까요?\n- 병합: 기존 기록을 유지하면서 새로운 기록 추가\n- 덮어쓰기: 기존 기록을 모두 지우고 백업 데이터로 완전 교체"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.restore(overwrite = inspection.isFullBackup)
                    }
                ) {
                    Text(if (inspection.isFullBackup) "전체 복원 준비" else "병합하기")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = { viewModel.dismissRestore() }
                    ) {
                        Text("취소")
                    }
                    if (!inspection.isFullBackup) {
                        TextButton(
                            onClick = {
                                viewModel.restore(overwrite = true)
                            },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) {
                            Text("덮어쓰기")
                        }
                    }
                }
            }
        )
    }

    if (state.restartRequired) {
        AlertDialog(
            onDismissRequest = {},
            icon = {
                Icon(
                    imageVector = Icons.Default.CloudDownload,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            },
            title = { Text("전체 복원 준비 완료", fontWeight = FontWeight.Bold) },
            text = {
                Text("데이터를 안전하게 적용하려면 앱을 완전히 종료해야 합니다. 종료 후 앱을 다시 열면 기록·사진·앨범아트·분석·채팅·설정이 복원됩니다.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        (context as? Activity)?.finishAffinity()
                        Process.killProcess(Process.myPid())
                    }
                ) {
                    Text("앱 종료")
                }
            }
        )
    }

    // 처리 중 로딩 다이얼로그
    if (isProcessing) {
        AlertDialog(
            onDismissRequest = {},
            title = null,
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.padding(vertical = 8.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(36.dp))
                    Text(
                        text = processingMessage,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            },
            confirmButton = {}
        )
    }
}

@Composable
private fun SettingsCategoryCard(category: SettingsCategory, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("settingsCategory_${category.name}")
            .clip(AppCardDefaults.Shape).clickable(onClick = onClick),
        shape = AppCardDefaults.Shape,
        color = AppCardDefaults.color(),
        border = AppCardDefaults.border(),
        tonalElevation = 0.dp,
        shadowElevation = AppCardDefaults.Elevation
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(category.title, style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold)
                Text(category.summary, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun SettingSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            modifier = Modifier.padding(start = 16.dp),
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.primary,
                checkedTrackColor = MaterialTheme.colorScheme.primaryContainer
            )
        )
    }
}
