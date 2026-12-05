package com.example.chatagent.feature.settings.presentation

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.chatagent.designsystem.components.AppCardDefaults
import com.example.chatagent.feature.chat.presentation.ChatViewModel
import com.example.chatagent.feature.chat.presentation.ModelImportRole
import com.example.chatagent.feature.chat.presentation.ModelManagerDialog
import com.example.chatagent.feature.onboarding.OnboardingViewModel
import com.example.chatagent.feature.onboarding.setupModels
import com.example.chatagent.feature.onboarding.ModelCandidateSelector
import com.example.chatagent.platform.ai.runtime.EngineStatus

@Composable
internal fun ModelSettingsCard(chat: ChatViewModel) {
    // Same Activity owner as onboarding: downloads survive tab changes and rotation.
    val downloads: OnboardingViewModel = viewModel()
    val download by downloads.uiState.collectAsState()
    val models by chat.uiState.collectAsState()
    var showManager by rememberSaveable { mutableStateOf(false) }
    var notice by rememberSaveable { mutableStateOf<String?>(null) }
    val downloading = download.downloading != null
    val chatBusy = models.isGenerating || models.isMemoryProcessing || models.isDeletingModel ||
        models.memoryInspector.embeddingBusy || models.status is EngineStatus.Loading ||
        models.downloadProgress != null
    val busy = downloading || chatBusy

    LaunchedEffect(downloads) { downloads.refreshModels() }
    LaunchedEffect(downloading) {
        if (!downloading) chat.scanAndAutoLoadModel()
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = AppCardDefaults.Shape,
        color = AppCardDefaults.color(),
        border = AppCardDefaults.border(),
        shadowElevation = AppCardDefaults.Elevation
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("AI 모델 다운로드 및 설정", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("Hugging Face에서 기본 모델을 받거나, 가지고 있는 GGUF 파일을 불러와 역할별로 설정할 수 있어요.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ModelCandidateSelector(download.generationIndex, !busy) { index ->
                notice = null
                downloads.selectGeneration(index)
            }
            download.selectedIndices.forEach { index ->
                val model = setupModels[index]
                Surface(color = AppCardDefaults.color(inset = true), shape = AppCardDefaults.InsetShape, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(model.title, style = MaterialTheme.typography.titleSmall)
                        Text(model.description, style = MaterialTheme.typography.bodySmall)
                        Text(when {
                            index in download.ready -> "다운로드 완료 ✓"
                            download.downloading == index -> "다운로드 중 · ${(download.progress * 100).toInt()}%"
                            else -> "다운로드 필요"
                        }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        if (download.downloading == index) LinearProgressIndicator(progress = { download.progress }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
            Text("전체 ${download.storageDescription} · Wi-Fi 연결을 권장해요. 다운로드 중에는 앱을 열어 두세요.", style = MaterialTheme.typography.bodySmall)
            download.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            if (!download.selectedModelsReady) {
                Button(onClick = { notice = null; downloads.download(applyModels = false) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text(if (downloading) "다운로드 중…" else if (download.error != null) "다운로드 다시 시도" else "선택한 모델 다운로드")
                }
            }
            OutlinedButton(onClick = {
                downloads.applyDownloadedModels()
                chat.scanAndAutoLoadModel()
                notice = "선택한 모델을 대화·기억 정리·구조화·기록 검색에 적용했어요."
            }, enabled = !busy && download.selectedModelsReady, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("선택한 모델 적용")
            }
            HorizontalDivider()
            Text("현재 모델", style = MaterialTheme.typography.titleSmall)
            ModelAssignment("이미지 모델 · mmproj", models.projectorFile?.name)
            ModelAssignment("대화", models.activeModelFile?.name)
            ModelAssignment("기억 정리", models.extractionModelFile?.name)
            ModelAssignment("검색 조건 구조화", models.queryExtractorModelFile?.name)
            ModelAssignment("Tool calling", models.toolCallingModelFile?.name ?: "자동 · 구조화 모델 → 대화 모델")
            ModelAssignment("기록 검색 · 임베딩", models.embeddingModelFile?.name)
            notice?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer) }
            OutlinedButton(onClick = { chat.scanAndAutoLoadModel(); showManager = true }, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("모델 선택 · 로컬 파일 불러오기")
            }
            if (chatBusy) Text("AI 작업이 끝나면 모델 설정을 변경할 수 있어요.", style = MaterialTheme.typography.bodySmall)
        }
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(showManager, models.notice) {
        if (showManager) models.notice?.let {
            android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show()
            chat.consumeNotice()
        }
    }
    if (showManager) ModelManagerDialog(
        availableModels = models.availableModels,
        conversationModel = models.activeModelFile,
        extractionModel = models.extractionModelFile,
        queryExtractorModel = models.queryExtractorModelFile,
        toolCallingModel = models.toolCallingModelFile,
        embeddingModel = models.embeddingModelFile,
        projector = models.projectorFile,
        onProjectorPicked = chat::importProjector,
        importProgress = models.downloadProgress,
        isBusy = busy,
        conversationSelectionEnabled = !busy,
        auxiliarySelectionEnabled = !busy,
        onConversationModelSelected = { chat.loadModel(it) },
        onConversationModelCleared = chat::clearConversationModel,
        onExtractionModelSelected = chat::selectExtractionModel,
        onExtractionModelCleared = chat::clearExtractionModel,
        onQueryExtractorModelSelected = chat::selectQueryExtractorModel,
        onToolCallingModelSelected = chat::selectToolCallingModel,
        onQueryExtractorModelCleared = chat::clearQueryExtractorModel,
        onToolCallingModelCleared = chat::clearToolCallingModel,
        onEmbeddingModelSelected = chat::selectEmbeddingModel,
        onEmbeddingModelCleared = chat::clearEmbeddingModel,
        onDeleteModel = chat::deleteModel,
        onUriPicked = { uri, name, role ->
            when (role) {
                ModelImportRole.CONVERSATION -> chat.loadModelFromUri(uri, name)
                ModelImportRole.EXTRACTION -> chat.loadExtractionModelFromUri(uri, name)
                ModelImportRole.QUERY_EXTRACTOR -> chat.loadQueryExtractorModelFromUri(uri, name)
                ModelImportRole.TOOL_CALLING -> chat.loadToolCallingModelFromUri(uri, name)
                ModelImportRole.EMBEDDING -> chat.loadEmbeddingModelFromUri(uri, name)
            }
        },
        onDismiss = { showManager = false }
    )

}

@Composable
private fun ModelAssignment(role: String, name: String?) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(role, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(name ?: "선택 안 함", style = MaterialTheme.typography.bodySmall)
    }
}
