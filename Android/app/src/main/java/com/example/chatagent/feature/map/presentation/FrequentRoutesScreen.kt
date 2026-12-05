package com.example.chatagent.feature.map.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import com.example.chatagent.feature.history.presentation.map.util.formatClusterDateTime
import kotlinx.coroutines.CancellationException
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import com.example.chatagent.feature.map.domain.Neighborhood
import com.example.chatagent.feature.map.domain.Neighborhoods
import com.example.chatagent.feature.map.domain.NeighborhoodAutoName
import com.example.chatagent.feature.map.domain.formatNeighborhoodRadius
import kotlinx.coroutines.withTimeoutOrNull
import com.example.chatagent.feature.map.data.NeighborhoodStore
import com.example.chatagent.feature.map.data.NeighborhoodNameResolver
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.chatagent.feature.history.data.HistoryRepository
import com.example.chatagent.feature.history.presentation.map.engine.MapLibrePrototypeScreen
import com.example.chatagent.feature.history.presentation.map.engine.rememberMapLibrePrototypeController
import com.example.chatagent.feature.history.presentation.map.route.RouteDensityAnalyzer
import com.example.chatagent.feature.map.domain.speedFilteredRoutes
import com.example.chatagent.feature.walking.data.WalkTracker
import com.example.chatagent.platform.map.route.DensityRoadSegment
import com.example.chatagent.platform.map.route.RoadDensityTier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun frequentRouteColor(tier: RoadDensityTier, themeColor: Color): Color =
    lerp(Color.White, themeColor, 0.25f + (tier.level - 1) * 0.1875f)

@Composable
internal fun FrequentRoutesScreen(
    historyRepository: HistoryRepository,
    walkTracker: WalkTracker,
    bottomNavigationPadding: Dp
) {
    val records by historyRepository.records.collectAsState()
    val walk by walkTracker.state.collectAsState()
    val controller = rememberMapLibrePrototypeController()
    val themeColor = MaterialTheme.colorScheme.primary
    val context = LocalContext.current
    val store = remember(context) { NeighborhoodStore(context) }
    val storeMutex = remember { Mutex() }
    val attemptedAutoNames = remember { mutableSetOf<String>() }
    val scope = rememberCoroutineScope()
    var neighborhoods by remember { mutableStateOf(emptyList<Neighborhood>()) }
    var selectedRegime by rememberSaveable { mutableStateOf("slow_medium") }
    var initialFilterResolved by rememberSaveable { mutableStateOf(false) }
    var selectedNeighborhoodId by rememberSaveable { mutableStateOf<String?>(null) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var aliasDraft by rememberSaveable { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    val currentRecords by rememberUpdatedState(records)
    LaunchedEffect(records) {
        storeMutex.withLock {
            runCatching {
                withContext(Dispatchers.IO) {
                    val groups = Neighborhoods.reconcile(records, store.load()).map { group ->
                        val dongs = try {
                            NeighborhoodNameResolver.coverage(context, group.cellIds)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) { emptyList() }
                        if (dongs.isNotEmpty()) group.copy(defaultName = dongs.first().name, dongs = dongs)
                        else group
                    }
                    store.save(groups)
                    groups
                }
            }.onSuccess { neighborhoods = it }
                .onFailure {
                    if (it is CancellationException) throw it
                    saveError = "동네 정보를 불러오지 못했습니다"
                }
        }
    }
    // Replace numbered or district-level automatic names when a dong name is available.
    // A user's alias always wins in Neighborhood.name.
    LaunchedEffect(neighborhoods) {
        neighborhoods.filter {
            it.recordIds.isNotEmpty() && it.dongs.isEmpty() && it.id !in attemptedAutoNames &&
                (NeighborhoodAutoName.needsLookup(it.defaultName) ||
                    NeighborhoodAutoName.needsDongUpgrade(it.defaultName))
        }
            .forEach { candidate ->
                attemptedAutoNames += candidate.id
                val resolved = try {
                    withTimeoutOrNull(8_000) {
                        NeighborhoodNameResolver.resolve(context, candidate.anchor,
                            requireDong = NeighborhoodAutoName.needsDongUpgrade(candidate.defaultName))
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) { null }
                if (resolved.isNullOrBlank()) return@forEach
                storeMutex.withLock {
                    val changed = withContext(Dispatchers.IO) {
                        val saved = store.load()
                        if (saved.none { it.id == candidate.id && it.defaultName != resolved &&
                                (NeighborhoodAutoName.needsLookup(it.defaultName) ||
                                    NeighborhoodAutoName.needsDongUpgrade(it.defaultName)) }) {
                            false
                        } else {
                            store.save(saved.map { group ->
                                if (group.id == candidate.id)
                                    group.copy(defaultName = resolved) else group
                            })
                            true
                        }
                    }
                    if (changed) neighborhoods = neighborhoods.map { group ->
                        if (group.id == candidate.id)
                            group.copy(defaultName = resolved) else group
                    }
                }
            }
    }
    val editing = neighborhoods.firstOrNull { it.id == editingId }
    if (editing != null) {
        AlertDialog(
            onDismissRequest = { if (!saving) editingId = null },
            title = { Text("동네 이름 수정") },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("${editing.visitDays.size}일 방문 · 경로 ${editing.recordIds.size}개")
                    Text("반경 ${formatNeighborhoodRadius(editing.radiusMeters)} · 중심에서 가장 먼 경로 표본 기준",
                        style = MaterialTheme.typography.bodySmall)
                    if (editing.dongs.isNotEmpty()) {
                        Text("포함된 동", style = MaterialTheme.typography.labelMedium)
                        editing.dongs.forEach { dong ->
                            Text("${dong.name} · ${dong.cellCount}개 셀",
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    OutlinedTextField(
                        value = aliasDraft,
                        onValueChange = { aliasDraft = it.take(24) },
                        label = { Text("별칭") },
                        placeholder = { Text(editing.defaultName) },
                        supportingText = { Text("비워두면 기본 이름을 사용합니다 · 최대 24자") },
                        singleLine = true,
                        enabled = !saving
                    )
                    Text("포함된 경로", style = MaterialTheme.typography.labelMedium)
                    records.filter { it.id in editing.recordIds }.sortedByDescending { it.timestamp }
                        .take(5).forEach { record ->
                            Text(formatClusterDateTime(record.timestamp) +
                                record.note.takeIf { it.isNotBlank() }?.let { " · ${it.take(40)}" }.orEmpty(),
                                style = MaterialTheme.typography.bodySmall)
                        }
                    if (editing.recordIds.size > 5) Text("외 ${editing.recordIds.size - 5}개 경로",
                        style = MaterialTheme.typography.bodySmall)
                    saveError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = !saving, onClick = {
                    saving = true
                    scope.launch {
                        try {
                            storeMutex.withLock {
                                val updated = withContext(Dispatchers.IO) {
                                    val groups = Neighborhoods.reconcile(currentRecords, store.load())
                                        .map { if (it.id == editing.id) it.copy(alias = aliasDraft.trim()) else it }
                                    store.save(groups)
                                    groups
                                }
                                neighborhoods = updated
                            }
                            editingId = null
                            saveError = null
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            saveError = "저장하지 못했습니다. 다시 시도해주세요."
                        } finally { saving = false }
                    }
                }) { Text(if (saving) "저장 중…" else "저장") }
            },
            dismissButton = { TextButton(enabled = !saving, onClick = { editingId = null }) { Text("취소") } }
        )
    }
    val activeNeighborhoods = remember(neighborhoods) { neighborhoods.filter { it.recordIds.isNotEmpty() } }
    LaunchedEffect(activeNeighborhoods) {
        if (!initialFilterResolved && activeNeighborhoods.isNotEmpty() &&
            activeNeighborhoods.none { it.speedRegime == selectedRegime }) {
            selectedRegime = activeNeighborhoods.first().speedRegime
        }
        if (activeNeighborhoods.isNotEmpty()) initialFilterResolved = true
        if (selectedNeighborhoodId != null && activeNeighborhoods.none { it.id == selectedNeighborhoodId }) {
            selectedNeighborhoodId = null
        }
    }
    val regimeNeighborhoods = remember(activeNeighborhoods, selectedRegime) {
        activeNeighborhoods.filter { selectedRegime == "all" || it.speedRegime == selectedRegime }
    }
    val selectedNeighborhood = regimeNeighborhoods.firstOrNull { it.id == selectedNeighborhoodId }
    val mapNeighborhoods = selectedNeighborhood?.let(::listOf) ?: regimeNeighborhoods
    val visibleSegments by produceState(initialValue = emptyList<DensityRoadSegment>(),
        key1 = records, key2 = selectedRegime,
        key3 = Triple(selectedNeighborhood?.recordIds, selectedNeighborhood?.speedRegime, themeColor)) {
        value = withContext(Dispatchers.Default) {
            val visibleRecords = speedFilteredRoutes(records,
                selectedNeighborhood?.speedRegime ?: selectedRegime, selectedNeighborhood?.recordIds)
            RouteDensityAnalyzer.analyzeRoadSegments(visibleRecords, defaultThemeColor = Color.Gray)
                .map { it.copy(color = frequentRouteColor(it.tier, themeColor), isSelected = false) }
        }
    }
    val neighborhoodOverview = remember(regimeNeighborhoods) {
        regimeNeighborhoods.map { it.anchor }
    }
    val overviewAreas = remember(regimeNeighborhoods) {
        regimeNeighborhoods.map { it.anchor to it.radiusMeters }
    }
    Box(modifier = Modifier.fillMaxSize()) {
        MapLibrePrototypeScreen(
            cells = emptyList(),
            paintedCells = emptyList(),
            historyPoints = emptyList(),
            clusterPoints = emptyList(),
            selectedRoutes = emptyList(),
            frequentRouteSegments = visibleSegments,
            neighborhoods = mapNeighborhoods,
            overviewRoutePoints = neighborhoodOverview,
            onNeighborhoodClick = { id ->
                neighborhoods.firstOrNull { it.id == id }?.let {
                    editingId = id
                    aliasDraft = it.alias
                    saveError = null
                }
            },
            currentPosition = walk.currentPosition,
            hasAccurateLocation = walk.hasAccurateLocation,
            bearingDegrees = walk.bearingDegrees,
            onHistoryPointClick = {},
            controller = controller,
            useMinimalBaseStyle = false,
            modifier = Modifier.fillMaxSize()
        )
        Surface(
            modifier = Modifier.align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = bottomNavigationPadding + 16.dp),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = if (records.none { it.routePoints.size >= 2 }) "저장된 산책 경로가 없습니다"
                        else "자주 지날수록 진한 색 · 산책 기록 수",
                    style = MaterialTheme.typography.labelMedium
                )
                Text("속도를 고른 뒤 군집을 선택하세요 · 지도 이름을 눌러 별칭 수정",
                    style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("slow_medium" to "걷기", "medium_fast" to "비걷기", "all" to "전체")
                        .forEach { (regime, label) ->
                            val count = activeNeighborhoods.count {
                                regime == "all" || it.speedRegime == regime
                            }
                            FilterChip(selected = selectedRegime == regime,
                                onClick = {
                                    selectedRegime = regime
                                    selectedNeighborhoodId = null
                                },
                                label = { Text("$label $count") })
                        }
                }
                if (regimeNeighborhoods.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        regimeNeighborhoods.sortedBy { it.name }
                            .forEach { group ->
                                FilterChip(selected = selectedNeighborhoodId == group.id,
                                    onClick = {
                                        val padding = (80 * context.resources.displayMetrics.density).toInt()
                                        if (selectedNeighborhoodId == group.id) {
                                            selectedNeighborhoodId = null
                                            controller.fitAreas(overviewAreas, paddingPx = padding)
                                        } else {
                                            selectedNeighborhoodId = group.id
                                            controller.fitAround(group.anchor, group.radiusMeters,
                                                paddingPx = padding)
                                        }
                                    },
                                    label = {
                                        val speed = when (group.speedRegime) {
                                            "slow_medium" -> "걷기 "
                                            "medium_fast" -> "비걷기 "
                                            else -> ""
                                        }
                                        Text("${if (selectedRegime == "all") speed else ""}${group.name} · ${group.recordIds.size}경로")
                                    })
                            }
                    }
                } else if (activeNeighborhoods.isNotEmpty()) {
                    Text("선택한 속도에 해당하는 군집이 없습니다",
                        style = MaterialTheme.typography.bodySmall)
                }
                if (selectedNeighborhood != null) {
                    Text("반경 ${formatNeighborhoodRadius(selectedNeighborhood.radiusMeters)} · 중심에서 가장 먼 경로 표본 기준",
                        style = MaterialTheme.typography.bodySmall)
                    if (selectedNeighborhood.dongs.isNotEmpty()) {
                        val names = selectedNeighborhood.dongs.take(4).joinToString(" · ") { it.name }
                        val extra = selectedNeighborhood.dongs.size - 4
                        Text("포함 동: $names${if (extra > 0) " 외 ${extra}곳" else ""}",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = {
                            selectedNeighborhoodId = null
                            controller.fitAreas(overviewAreas,
                                paddingPx = (80 * context.resources.displayMetrics.density).toInt())
                        }) { Text("전체 보기") }
                        TextButton(onClick = {
                            editingId = selectedNeighborhood.id
                            aliasDraft = selectedNeighborhood.alias
                            saveError = null
                        }) { Text("별칭 수정") }
                    }
                }
                if (editingId == null) saveError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    RoadDensityTier.entries.forEach { tier ->
                        Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(Modifier.size(10.dp).background(frequentRouteColor(tier, themeColor), CircleShape))
                            Text(if (tier == RoadDensityTier.AVENUE) "5+" else tier.level.toString(),
                                style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}
