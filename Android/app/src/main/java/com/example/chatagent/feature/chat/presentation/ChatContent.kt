package com.example.chatagent.feature.chat.presentation

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import com.example.chatagent.feature.chat.context.PhotoContextRouter
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.chatagent.feature.chat.context.HistoryFocusStatus
import com.example.chatagent.platform.ai.runtime.EngineStatus

@Composable
internal fun ChatContent(
    modifier: Modifier = Modifier,
    viewModel: ChatViewModel = viewModel(),
    conversationHeight: Dp? = null,
    characterPosition: Offset? = null,
    onInputTop: ((Float) -> Unit)? = null
) {
    val uiState by viewModel.uiState.collectAsState()
    val hasCharacter = conversationHeight != null
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    var showModelDialog by remember { mutableStateOf(false) }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var showMemoryInspector by remember { mutableStateOf(false) }
    var showDeleteConversationsDialog by remember { mutableStateOf(false) }
    var comparisonRecordId by rememberSaveable(uiState.historyEnabled) { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    var pickedPhoto by rememberSaveable(uiState.memoryInspector.conversationId) { mutableStateOf<String?>(null) }
    val lastUser = uiState.messages.lastOrNull { it.isUser }
    var detachedFrom by rememberSaveable(uiState.memoryInspector.conversationId) { mutableStateOf<String?>(null) }
    // 직전 실제 전송을 기준으로 자동 전환하므로 추천 버튼이나 복원된 대화도 같은 상태를 표시한다.
    val activePhoto = lastUser?.takeUnless { it.id == detachedFrom }?.photoUri
    val photoUri = pickedPhoto ?: activePhoto
    var linkingPhoto by rememberSaveable { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            try {
                // 저장된 말풍선을 다시 열어도 원본 사진을 읽을 수 있게 한다.
                context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                pickedPhoto = uri.toString()
            } catch (error: SecurityException) {
                Toast.makeText(context, "사진 읽기 권한을 얻지 못했습니다.", Toast.LENGTH_SHORT).show()
            }
        }
    }
    val selectedHistory = uiState.selectedHistoryId?.let { selectedId ->
        uiState.historyRecords.firstOrNull { it.id == selectedId }
    }

    val candidateRecords = if (
        uiState.memoryInspector.context.focusStatus == HistoryFocusStatus.CANDIDATE &&
            (uiState.memoryInspector.context.candidateHistoryIds.size in 2..3 ||
                uiState.showExtendedCandidateCards)
    ) {
        uiState.memoryInspector.context.candidateHistoryIds.mapNotNull { id ->
            uiState.historyRecords.firstOrNull { it.id == id }
        }
    } else emptyList()

    LaunchedEffect(uiState.notice) {
        uiState.notice?.let { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            if (message.endsWith("모델을 불러왔습니다.")) {
                showModelDialog = false
            }
            viewModel.consumeNotice()
        }
    }

    // 새 토큰 또는 메시지 수신, 또는 키보드 노출 시 스크롤 자동 이동
    val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val lastMessageTextLength = uiState.messages.lastOrNull()?.text?.length ?: 0
    LaunchedEffect(uiState.messages.size, lastMessageTextLength, candidateRecords.size, imeBottom) {
        if (uiState.messages.isNotEmpty()) {
            val lastItem = uiState.messages.lastIndex +
                if (hasCharacter && candidateRecords.isNotEmpty()) 1 else 0
            listState.animateScrollToItem(lastItem)
        }
    }

    fun onSend(text: String) {
        // 모델 전환 등으로 세션이 전송을 거절하면 입력한 문장을 유지한다.
        val target = PhotoContextRouter.resolve(text, pickedPhoto, activePhoto, uiState.messages)
        if (viewModel.sendMessage(text, target)) {
            inputText = ""
            pickedPhoto = null
        }
    }

    val contextHeader: @Composable () -> Unit = {
        ChatContextHeader(
            selectedRecord = selectedHistory,
            recordCount = uiState.historyRecordCount,
            historyEnabled = uiState.historyEnabled,
            status = uiState.status,
            activeModelName = uiState.activeModelFile?.name,
            isMemoryProcessing = uiState.isMemoryProcessing,
            memoryProcessorStatus = uiState.memoryInspector.processorStatus,
            isSavingMemo = uiState.isSavingMemo,
            selectionEnabled = !uiState.isGenerating && !uiState.isMemoryProcessing,
            summaryEnabled = selectedHistory != null &&
                !uiState.isGenerating && !uiState.isMemoryProcessing && !uiState.isSavingMemo,
            onSelectConversation = { showHistoryDialog = true },
            onSummarizeConversation = viewModel::summarizeConversationToMemo,
            onModelClick = { showModelDialog = true },
            onMemoryInspectorClick = {
                showMemoryInspector = true
            },
            onDeleteConversationsClick = { showDeleteConversationsDialog = true }
        )
    }
    val candidateCards: @Composable () -> Unit = {
        if (candidateRecords.isNotEmpty()) {
            CandidateHistoryCards(
                records = candidateRecords,
                enabled = !uiState.isGenerating && !uiState.isMemoryProcessing,
                onSelect = viewModel::confirmHistoryCandidate
            )
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(if (hasCharacter) Color.Transparent else MaterialTheme.colorScheme.background)
            .imePadding()
    ) {
        // Leave the remaining space below the conversation clear for the character.
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().then(
                    if (conversationHeight != null) Modifier.heightIn(max = conversationHeight)
                    else Modifier.fillMaxHeight()
                ).clipToBounds()
            ) {
                // Keep the floating context card outside the scrollable conversation.
                Box(Modifier.fillMaxWidth().padding(top = if (hasCharacter) 8.dp else 0.dp)) {
                    contextHeader()
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(
                        horizontal = if (hasCharacter) 0.dp else 16.dp,
                        vertical = if (hasCharacter) 8.dp else 16.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(uiState.messages, key = { it.id }) { msg ->
                        val isLastAssistant = !msg.isUser && msg.id == uiState.messages.lastOrNull()?.id
                        Box(Modifier.padding(horizontal = if (hasCharacter) 16.dp else 0.dp)) {
                            ChatBubble(
                                message = msg,
                                onLinkPhoto = { linkingPhoto = it },
                                onSelectPhoto = if (uiState.isGenerating) null else ({ uri -> pickedPhoto = uri }),
                                isStreaming = isLastAssistant && uiState.isGenerating,
                                onPasteToInput = { inputText = it },
                                showDetails = !hasCharacter,
                                tailTargetInRoot = characterPosition.takeIf { hasCharacter && isLastAssistant },
                                routeRecord = msg.routeHistoryId?.let { id -> uiState.historyRecords.firstOrNull { it.id == id } },
                                onCompareRoute = if (uiState.historyEnabled) ({ id -> comparisonRecordId = id }) else null
                            )
                        }
                    }
                    if (hasCharacter && candidateRecords.isNotEmpty()) {
                        item(key = "character_candidates") { candidateCards() }
                    }
                }
                if (!hasCharacter) {
                    if (!uiState.isGenerating && !uiState.isMemoryProcessing) {
                        QuickPromptRow(
                            prompts = ChatQuickPrompts,
                            enabled = true,
                            onPromptClick = ::onSend
                        )
                    }
                    candidateCards()
                }
            }
        }

        val inputEnabled = !uiState.isGenerating && !uiState.isMemoryProcessing
        if (photoUri != null) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                coil.compose.AsyncImage(photoUri, "현재 대화 사진", Modifier.size(48.dp))
                TextButton(onClick = { pickedPhoto = null; detachedFrom = lastUser?.id }, enabled = inputEnabled) { Text("사진 해제") }
            }
        }
        Row(Modifier.padding(horizontal = 12.dp)) {
            TextButton(onClick = {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }, enabled = inputEnabled) { Text(if (photoUri == null) "사진 첨부" else "사진 변경") }
            androidx.compose.material3.TextButton(
                onClick = viewModel::recommendWalk,
                enabled = !uiState.isGenerating && !uiState.isMemoryProcessing && !uiState.memoryInspector.embeddingBusy
            ) { androidx.compose.material3.Text("산책 추천") }
            if (uiState.historyEnabled && selectedHistory?.isWalkRecord == true) {
                // 직접 선택한 산책도 추천 카드를 먼저 만들 필요 없이 같은 기준으로 비교한다.
                androidx.compose.material3.TextButton(onClick = { comparisonRecordId = selectedHistory.id }) {
                    androidx.compose.material3.Text(stringResource(com.walkmate.R.string.compare_selected_walk))
                }
            }
        }
        ChatInputBar(
            inputText = inputText,
            hasPhoto = photoUri != null,
            isGenerating = uiState.isGenerating,
            isMemoryProcessing = uiState.isMemoryProcessing,
            onInputChange = {
                inputText = it
                viewModel.onConversationActivity()
            },
            onSend = { onSend(inputText) },
            onStop = viewModel::stopGeneration,
            modifier = Modifier.onGloballyPositioned { onInputTop?.invoke(it.positionInRoot().y) }
        )
    }

    if (showModelDialog) {
        ModelManagerDialog(
            availableModels = uiState.availableModels,
            conversationModel = uiState.activeModelFile,
            extractionModel = uiState.extractionModelFile,
            queryExtractorModel = uiState.queryExtractorModelFile,
            toolCallingModel = uiState.toolCallingModelFile,
            embeddingModel = uiState.embeddingModelFile,
            projector = uiState.projectorFile,
            onProjectorPicked = viewModel::importProjector,
            importProgress = uiState.downloadProgress,
            isBusy = uiState.isDeletingModel || uiState.downloadProgress != null || uiState.status is EngineStatus.Loading || uiState.isMemoryProcessing || uiState.memoryInspector.embeddingBusy,
            conversationSelectionEnabled = !uiState.isGenerating &&
                uiState.downloadProgress == null &&
                !uiState.isDeletingModel &&
                uiState.status !is EngineStatus.Loading &&
                !uiState.isMemoryProcessing &&
                !uiState.memoryInspector.embeddingBusy,
            auxiliarySelectionEnabled = uiState.downloadProgress == null &&
                !uiState.isDeletingModel &&
                !uiState.isMemoryProcessing &&
                !uiState.memoryInspector.embeddingBusy,
            onConversationModelSelected = { file -> viewModel.loadModel(file) },
            onConversationModelCleared = { viewModel.clearConversationModel() },
            onExtractionModelSelected = { file -> viewModel.selectExtractionModel(file) },
            onExtractionModelCleared = { viewModel.clearExtractionModel() },
            onQueryExtractorModelSelected = { file -> viewModel.selectQueryExtractorModel(file) },
            onToolCallingModelSelected = { file -> viewModel.selectToolCallingModel(file) },
            onQueryExtractorModelCleared = { viewModel.clearQueryExtractorModel() },
            onToolCallingModelCleared = { viewModel.clearToolCallingModel() },
            onEmbeddingModelSelected = { file -> viewModel.selectEmbeddingModel(file) },
            onEmbeddingModelCleared = { viewModel.clearEmbeddingModel() },
            onDeleteModel = viewModel::deleteModel,
            onUriPicked = { uri, name, role ->
                when (role) {
                    ModelImportRole.CONVERSATION -> viewModel.loadModelFromUri(uri, name)
                    ModelImportRole.EXTRACTION -> viewModel.loadExtractionModelFromUri(uri, name)
                    ModelImportRole.QUERY_EXTRACTOR -> viewModel.loadQueryExtractorModelFromUri(uri, name)
                    ModelImportRole.TOOL_CALLING -> viewModel.loadToolCallingModelFromUri(uri, name)
                    ModelImportRole.EMBEDDING -> viewModel.loadEmbeddingModelFromUri(uri, name)
                }
            },
            onDismiss = { showModelDialog = false }
        )
    }

    comparisonRecordId?.takeIf { uiState.historyEnabled }?.let { id ->
        WalkingCourseComparisonDialog(id, uiState.historyRecords,
            onOpenHistory = if (uiState.isGenerating || uiState.isMemoryProcessing) null else ({ historyId ->
                if (viewModel.selectHistory(historyId)) comparisonRecordId = null
            }),
            onDismiss = { comparisonRecordId = null })
    }
    linkingPhoto?.let { uri ->
        HistorySelectionDialog(records = uiState.historyRecords, selectedId = null, historyEnabled = true,
            onSelect = { id -> if (id != null) viewModel.linkPhoto(id, uri); linkingPhoto = null },
            onDismiss = { linkingPhoto = null }, onDisable = null)
    }
    if (showHistoryDialog) {
        HistorySelectionDialog(
            records = uiState.historyRecords,
            selectedId = uiState.selectedHistoryId,
            historyEnabled = uiState.historyEnabled,
            onSelect = { recordId ->
                viewModel.selectHistory(recordId)
                showHistoryDialog = false
            },
            onDisable = {
                viewModel.setHistoryEnabled(false)
                showHistoryDialog = false
            },
            onDismiss = { showHistoryDialog = false }
        )
    }

    if (showMemoryInspector) {
        MemoryInspectorDialog(
            viewModel = viewModel,
            onDismiss = { showMemoryInspector = false }
        )
    }

    if (showDeleteConversationsDialog) {
        DeleteConversationsDialog(
            enabled = !uiState.isGenerating && !uiState.isMemoryProcessing,
            onConfirm = {
                showDeleteConversationsDialog = false
                viewModel.deleteStoredConversations()
            },
            onDismiss = { showDeleteConversationsDialog = false }
        )
    }
}
