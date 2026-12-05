package com.example.chatagent.feature.onboarding

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.chatagent.capability.character.application.CharacterRepository
import com.example.chatagent.capability.character.domain.CharacterCatalog
import com.example.chatagent.feature.settings.presentation.AccentThemeSettingsCard

@Composable
fun OnboardingScreen(viewModel: OnboardingViewModel, characters: CharacterRepository, onFinished: () -> Unit) {
    val state by viewModel.uiState.collectAsState()
    val selectedCharacter by characters.selectedId.collectAsState()
    val titles = listOf("AI를 준비해요", "함께할 친구를 골라요", "나만의 색을 입혀요", "시작할 준비가 됐어요")
    val descriptions = listOf(
        "Hugging Face에서 모델을 받아 기기 안에서 대화하고 기록을 검색해요.",
        "산책과 일상을 함께할 친구예요. 나중에도 바꿀 수 있어요.",
        "좋아하는 색을 선택하면 앱에 바로 적용돼요.",
        "사용할 기능의 권한을 허용해 주세요. 허용하지 않아도 시작할 수 있어요."
    )
    BackHandler(enabled = state.step > 0) { viewModel.moveTo(state.step - 1) }
    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 24.dp)) {
            Spacer(Modifier.height(24.dp))
            Text("WALKMATE · 처음 시작하기", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(4) { index ->
                    LinearProgressIndicator(progress = { if (index <= state.step) 1f else 0f }, modifier = Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(24.dp))
            Text("${state.step + 1} / 4", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(titles[state.step], style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Text(descriptions[state.step], color = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                when (state.step) {
                    0 -> {
                        ModelCandidateSelector(state.generationIndex, state.downloading == null, viewModel::selectGeneration)
                        state.selectedIndices.forEach { index ->
                            val model = setupModels[index]
                            SetupCard {
                                Text(model.title, style = MaterialTheme.typography.titleMedium)
                                Text(model.description, style = MaterialTheme.typography.bodyMedium)
                                Text(when { index in state.ready -> "✓ 다운로드 완료"; state.downloading == index -> "다운로드 중 · ${(state.progress * 100).toInt()}%"; else -> "다운로드 대기" }, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                if (state.downloading == index) LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
                            }
                        }
                        Text("총 ${state.storageDescription}의 저장 공간이 필요해요. Wi-Fi 연결을 권장해요. 다운로드 중에는 앱을 열어 두세요.", style = MaterialTheme.typography.bodySmall)
                        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        Button(onClick = { viewModel.download() }, enabled = state.downloading == null, modifier = Modifier.fillMaxWidth()) {
                            Text(if (state.selectedModelsReady) "모델 적용하기" else if (state.error != null) "다시 다운로드" else "모델 다운로드")
                        }
                    }
                    1 -> CharacterCatalog.items.forEach { character ->
                        val selected = selectedCharacter == character.id
                        OutlinedCard(onClick = { characters.choose(character.id) }, modifier = Modifier.fillMaxWidth(), border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)) {
                            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(if (character.id == "rabbit") "🐰" else "🐹", style = MaterialTheme.typography.displayMedium)
                                Text(character.name + if (selected) "  ✓" else "", style = MaterialTheme.typography.titleLarge)
                                Text(if (character.id == "rabbit") "밝고 호기심 많은 다정한 친구" else "느긋하고 낙천적인 포근한 친구")
                            }
                        }
                    }
                    2 -> AccentThemeSettingsCard()
                    3 -> SetupPermissions()
                }
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state.step > 0) OutlinedButton(onClick = { viewModel.moveTo(state.step - 1) }) { Text("이전") }
                Button(onClick = {
                    if (state.step == 3) { viewModel.finish(); onFinished() } else viewModel.moveTo(state.step + 1)
                }, enabled = state.downloading == null, modifier = Modifier.weight(1f)) {
                    Text(if (state.step == 3) "WalkMate 시작하기" else if (state.step == 0 && !state.selectedModelsReady) "나중에 다운로드" else "다음")
                }
            }
        }
    }
}

@Composable
private fun SetupCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
private fun SetupPermissions() {
    val context = LocalContext.current
    var revision by remember { mutableIntStateOf(0) }
    var denied by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        revision++; denied = results.values.any { !it }
    }
    val permissions = buildList {
        add(Triple("위치", "산책 경로 기록과 주변 날씨", listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)))
        add(Triple("카메라", "산책 중 사진 촬영과 색 찾기", listOf(Manifest.permission.CAMERA)))
        add(Triple("마이크", "음악 분석을 위한 오디오 캡처", listOf(Manifest.permission.RECORD_AUDIO)))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            add(Triple("신체 활동", "산책 중 걸음 수를 휴대폰 센서로 측정", listOf(Manifest.permission.ACTIVITY_RECOGNITION)))
        }
        if (Build.VERSION.SDK_INT >= 33) add(Triple("알림", "산책 진행과 걸음 수 알림", listOf(Manifest.permission.POST_NOTIFICATIONS)))
    }
    permissions.forEach { (title, description, requested) ->
        val granted = remember(revision) { requested.any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED } }
        SetupCard {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(description, style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = { launcher.launch(requested.toTypedArray()) }, enabled = !granted) { Text(if (granted) "허용됨 ✓" else "권한 허용") }
        }
    }
    if (denied) {
        Text("권한을 거절했어요. 다시 요청할 수 없다면 앱 설정에서 허용해 주세요.", style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))) }) { Text("앱 설정 열기") }
    }
    Text("다른 앱 위에 표시와 음악 캡처의 추가 동의는 해당 기능을 사용할 때 설정할 수 있어요.", style = MaterialTheme.typography.bodySmall)
}

@Composable
internal fun ModelCandidateSelector(selectedIndex: Int, enabled: Boolean, onSelect: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("대화 모델 후보", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = selectedIndex == 0, onClick = { onSelect(0) }, enabled = enabled, label = { Text("Gemma 4 E2B") })
            FilterChip(selected = selectedIndex == 2, onClick = { onSelect(2) }, enabled = enabled, label = { Text("Qwen3 1.7B") })
        }
        Text("선택한 대화 모델과 기록 검색 모델을 다운로드해요.", style = MaterialTheme.typography.bodySmall)
    }
}
