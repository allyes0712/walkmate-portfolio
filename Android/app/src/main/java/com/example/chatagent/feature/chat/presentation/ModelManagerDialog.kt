package com.example.chatagent.feature.chat.presentation

import com.example.chatagent.designsystem.components.AppCardDefaults

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.chatagent.platform.ai.model.ModelFileStorage
import java.io.File

enum class ModelImportRole { CONVERSATION, EXTRACTION, QUERY_EXTRACTOR, TOOL_CALLING, EMBEDDING }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModelManagerDialog(
    availableModels: List<File>,
    conversationModel: File?,
    extractionModel: File?,
    queryExtractorModel: File?,
    toolCallingModel: File?,
    embeddingModel: File?,
    importProgress: Float?,
    isBusy: Boolean,
    conversationSelectionEnabled: Boolean,
    auxiliarySelectionEnabled: Boolean,
    onConversationModelSelected: (File) -> Unit,
    onConversationModelCleared: () -> Unit,
    onExtractionModelSelected: (File) -> Unit,
    onExtractionModelCleared: () -> Unit,
    onQueryExtractorModelSelected: (File) -> Unit,
    onToolCallingModelSelected: (File) -> Unit,
    onQueryExtractorModelCleared: () -> Unit,
    onToolCallingModelCleared: () -> Unit,
    onEmbeddingModelSelected: (File) -> Unit,
    onEmbeddingModelCleared: () -> Unit,
    onDeleteModel: (File) -> Unit,
    onUriPicked: (Uri, String, ModelImportRole) -> Unit,
    projector: File?,
    onProjectorPicked: (Uri) -> Unit,
    onDismiss: () -> Unit
) {
    var importRole by remember { mutableStateOf(ModelImportRole.CONVERSATION) }
    var modelPendingDeletion by remember { mutableStateOf<File?>(null) }
    val inferenceModels = remember(availableModels) {
        availableModels.filter(ModelFileStorage::isInferenceModel)
    }
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "custom_model.gguf"
            onUriPicked(uri, displayName, importRole)
        }
    }

    // 별도 선택기를 사용해 이미지 파일을 현재 텍스트 모델 역할에 할당하지 않는다.
    val projectorPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(onProjectorPicked)
    }

    Dialog(onDismissRequest = { if (!isBusy) onDismiss() }) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Memory,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "로컬 AI 모델 관리",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "대화·Extractor·임베딩 모델을 각각 선택",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (availableModels.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text("저장된 모델 파일", style = MaterialTheme.typography.titleSmall)
                    Text("삭제하면 이 파일을 사용하는 모든 역할의 선택이 해제됩니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    availableModels.forEach { model ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(model.name, style = MaterialTheme.typography.bodySmall)
                                Text("${ModelFileStorage.getModelSizeBytes(model).orEmptySizeMb()}MB",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(
                                onClick = { modelPendingDeletion = model },
                                enabled = !isBusy && conversationSelectionEnabled && auxiliarySelectionEnabled
                            ) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "${model.name} 삭제")
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                if (importProgress != null) {
                    Text(
                        text = "모델을 앱 저장소로 복사하는 중… ${(importProgress * 100).toInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { importProgress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                } else if (isBusy) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("모델 작업을 처리하는 중…", style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

                if (availableModels.isEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "발견된 로컬 AI 모델이 없습니다.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "GGUF 모델을 불러와 주세요.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                } else {
                    var conversationExpanded by remember { mutableStateOf(false) }
                    var extractionExpanded by remember { mutableStateOf(false) }
                    var queryExtractorExpanded by remember { mutableStateOf(false) }
                    var toolCallingExpanded by remember { mutableStateOf(false) }
                    var embeddingExpanded by remember { mutableStateOf(false) }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ModelRoleAccordion(
                            title = "대화 모델",
                            selected = conversationModel,
                            expanded = conversationExpanded,
                            onExpandedChange = { conversationExpanded = it },
                            models = inferenceModels,
                            enabled = conversationSelectionEnabled,
                            onSelect = onConversationModelSelected,
                            onClear = onConversationModelCleared
                        )
                        ModelRoleAccordion(
                            title = "메모리 관리 모델",
                            selected = extractionModel,
                            expanded = extractionExpanded,
                            onExpandedChange = { extractionExpanded = it },
                            models = inferenceModels,
                            enabled = auxiliarySelectionEnabled,
                            onSelect = onExtractionModelSelected,
                            onClear = onExtractionModelCleared
                        )
                        ModelRoleAccordion(
                            title = "Query Extractor 모델",
                            selected = queryExtractorModel,
                            expanded = queryExtractorExpanded,
                            onExpandedChange = { queryExtractorExpanded = it },
                            models = inferenceModels,
                            enabled = auxiliarySelectionEnabled,
                            onSelect = onQueryExtractorModelSelected,
                            onClear = onQueryExtractorModelCleared
                        )
                        ModelRoleAccordion(
                            title = "Tool calling 모델",
                            selected = toolCallingModel,
                            expanded = toolCallingExpanded,
                            onExpandedChange = { toolCallingExpanded = it },
                            models = inferenceModels,
                            enabled = auxiliarySelectionEnabled && conversationSelectionEnabled,
                            onSelect = onToolCallingModelSelected,
                            onClear = onToolCallingModelCleared
                        )
                        Text("Tool calling 미선택 시 구조화 모델, 없으면 대화 모델을 사용합니다.", style = MaterialTheme.typography.bodySmall)
                        ModelRoleAccordion(
                            title = "임베딩 모델",
                            selected = embeddingModel,
                            expanded = embeddingExpanded,
                            onExpandedChange = { embeddingExpanded = it },
                            models = availableModels.filter(ModelFileStorage::isEmbeddingModel),
                            enabled = auxiliarySelectionEnabled,
                            onSelect = onEmbeddingModelSelected,
                            onClear = onEmbeddingModelCleared
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                OutlinedButton(
                    onClick = { projectorPicker.launch(arrayOf("*/*")) },
                    enabled = !isBusy && conversationSelectionEnabled,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("이미지 모델 불러오기")
                }

                Text("mmproj · ${projector?.name ?: "선택 안 함"}", style = MaterialTheme.typography.bodySmall)
                Spacer(modifier = Modifier.height(8.dp))

                OutlinedButton(
                    onClick = { filePickerLauncher.launch(arrayOf("*/*")) },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Default.FileOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("GGUF 모델 불러오기")
                }

                Text("파일 불러오기 대상", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = importRole == ModelImportRole.CONVERSATION, onClick = { importRole = ModelImportRole.CONVERSATION }, label = { Text("대화") })
                    FilterChip(selected = importRole == ModelImportRole.EXTRACTION, onClick = { importRole = ModelImportRole.EXTRACTION }, label = { Text("Extractor") })
                    FilterChip(selected = importRole == ModelImportRole.QUERY_EXTRACTOR, onClick = { importRole = ModelImportRole.QUERY_EXTRACTOR }, label = { Text("구조화") })
                    FilterChip(selected = importRole == ModelImportRole.TOOL_CALLING, onClick = { importRole = ModelImportRole.TOOL_CALLING }, label = { Text("Tool calling") })
                    FilterChip(selected = importRole == ModelImportRole.EMBEDDING, onClick = { importRole = ModelImportRole.EMBEDDING }, label = { Text("임베딩") })
                }

                Spacer(modifier = Modifier.height(8.dp))

                TextButton(
                    onClick = onDismiss,
                    enabled = !isBusy,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("닫기")
                }
            }
        }
    }
    modelPendingDeletion?.let { model ->
        AlertDialog(
            onDismissRequest = { modelPendingDeletion = null },
            title = { Text("모델 파일 삭제") },
            text = { Text("${model.name} 파일을 앱 저장소에서 삭제할까요? 이 모델을 사용하는 역할의 선택도 해제됩니다.") },
            confirmButton = {
                TextButton(onClick = {
                    modelPendingDeletion = null
                    onDeleteModel(model)
                }, enabled = !isBusy) { Text("삭제") }
            },
            dismissButton = {
                TextButton(onClick = { modelPendingDeletion = null }) { Text("취소") }
            }
        )
    }
}

@Composable
private fun ModelRoleAccordion(
    title: String,
    selected: File?,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    models: List<File>,
    enabled: Boolean,
    onSelect: (File) -> Unit,
    onClear: () -> Unit
) {
    var modelMenuExpanded by remember { mutableStateOf(false) }
    val modelSizes = remember(models) {
        models.associateBy({ it.absolutePath }, ModelFileStorage::getModelSizeBytes)
    }
    Surface(
        shape = AppCardDefaults.InsetShape,
        color = AppCardDefaults.color(inset = true),
        border = AppCardDefaults.border(),
        shadowElevation = AppCardDefaults.InsetElevation,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.fillMaxWidth()) {
            TextButton(
                onClick = { onExpandedChange(!expanded) },
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                    Text(title, fontWeight = FontWeight.SemiBold)
                    Text(
                        selected?.name ?: "선택 안 함",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(if (expanded) "접기" else "펼치기")
            }
            if (expanded) {
                HorizontalDivider()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    OutlinedButton(
                        onClick = { modelMenuExpanded = true },
                        enabled = enabled,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            selected?.name ?: "선택 안 함",
                            modifier = Modifier.weight(1f),
                            maxLines = 1
                        )
                        Text("▼")
                    }
                    DropdownMenu(
                        expanded = modelMenuExpanded,
                        onDismissRequest = { modelMenuExpanded = false },
                        modifier = Modifier.fillMaxWidth(0.82f)
                    ) {
                        DropdownMenuItem(
                            text = { Text("선택 안 함") },
                            onClick = {
                                modelMenuExpanded = false
                                onClear()
                            },
                            enabled = enabled
                        )
                        models.forEach { model ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(model.name)
                                        Text(
                                            "${modelSizes[model.absolutePath].orEmptySizeMb()}MB",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                },
                                onClick = {
                                    modelMenuExpanded = false
                                    onSelect(model)
                                },
                                enabled = enabled
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun Long?.orEmptySizeMb(): Long = (this ?: 0L) / (1024L * 1024L)
