package com.example.chatagent.feature.sharing

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.presentation.components.formatRecordTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal class SharingActions(private val scope: CoroutineScope) {
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf("")

    fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        message = ""
        scope.launch {
            try { block() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                message = if (failure is SharingError) failure.message.orEmpty()
                    else "공유 서버에 연결하지 못했어요. 연결을 확인한 뒤 다시 시도해 주세요."
            } finally { busy = false }
        }
    }
}

@Composable
internal fun rememberSharingActions(): SharingActions {
    val scope = rememberCoroutineScope()
    return remember(scope) { SharingActions(scope) }
}

/** 기록과 실시간 위치 모두 사용자가 수신할 친구를 고른 뒤에만 공유한다. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FriendSharingSheet(
    api: FriendSharingApi,
    onDismiss: () -> Unit,
    record: HistoryItem? = null,
    live: LiveWalkSharing? = null,
    canStartLive: Boolean = false,
    feed: FriendLocationFeed = FriendLocationFeed(),
    onLocate: (FriendLocation) -> Unit = {}
) {
    val profile by api.profile.collectAsState()
    var selected by remember { mutableStateOf<WalkFriend?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val title = selected?.let { "${it.name}님과 공유한 기록" } ?: when {
                    record != null -> "이동 기록 공유"
                    live != null -> "친구 위치"
                    else -> "친구와 공유"
                }
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = onDismiss) { Text("닫기") }
            }
            val friend = selected
            when {
                !api.configured -> Text("이 빌드에 공유 서버 주소가 필요합니다. walkSharing.baseUrl에 HTTPS 주소를 설정해 주세요.")
                profile == null -> RegisterProfile(api)
                friend != null -> key(friend.id) { FriendWalks(api, friend, onBack = { selected = null }) }
                else -> FriendPicker(api, record, live, canStartLive, feed, onLocate) { selected = it }
            }
        }
    }
}

@Composable
private fun RegisterProfile(api: FriendSharingApi) {
    val actions = rememberSharingActions()
    var name by remember { mutableStateOf("") }
    if (api.needsNewProfile) Text("저장된 프로필을 읽지 못했어요. 새 프로필을 만들면 친구를 다시 연결할 수 있어요.")
    Text("친구에게 표시할 이름을 정해 주세요. 이 기기에서 친구를 연결하고 산책을 공유할 수 있어요.")
    OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("내 이름") })
    Button(onClick = { actions.run { api.register(name) } },
        enabled = !actions.busy && name.trim().length in 1..32) { Text("공유 프로필 만들기") }
    ActionStatus(actions)
}

@Composable
private fun FriendPicker(
    api: FriendSharingApi, record: HistoryItem?, live: LiveWalkSharing?, canStartLive: Boolean,
    feed: FriendLocationFeed, onLocate: (FriendLocation) -> Unit, onSelect: (WalkFriend) -> Unit
) {
    val actions = rememberSharingActions()
    var friends by remember { mutableStateOf<List<WalkFriend>?>(null) }
    var showInvite by remember { mutableStateOf(false) }
    val target = live?.target?.collectAsState()?.value
    val liveMessage = live?.message?.collectAsState()?.value.orEmpty()
    fun refresh() = actions.run { friends = api.friends() }
    LaunchedEffect(api) { refresh() }
    if (record != null) Text("선택한 친구에게 이 기록의 날짜, 이동 경로, 거리와 시간을 공유합니다.")
    if (live != null) {
        if (target == null) Text(if (canStartLive) "이번 산책 동안 내 위치를 볼 친구를 선택하세요." else "산책을 재개하면 내 위치를 공유할 수 있어요.")
        if (liveMessage.isNotBlank()) Text(liveMessage)
        if (target != null) OutlinedButton(onClick = live::stop) { Text("${target.friend.name}님에게 위치 공유 중지") }
        Text("나에게 위치를 공유하는 친구", style = MaterialTheme.typography.titleSmall)
        if (feed.locations.isEmpty()) Text(feed.message.ifBlank { "현재 표시할 친구 위치가 없어요." })
        feed.locations.forEach { pin ->
            TextButton(onClick = { onLocate(pin) }) { Text("${pin.friend.name}님 지도에서 보기") }
        }
        HorizontalDivider()
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("내 친구", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        TextButton(onClick = ::refresh, enabled = !actions.busy) { Text("새로고침") }
        if (friends?.isEmpty() != true) TextButton(onClick = { showInvite = !showInvite }) {
            Text(if (showInvite) "초대 닫기" else "친구 연결")
        }
    }
    if (showInvite || friends?.isEmpty() == true) {
        FriendInvites(api, actions, onConnected = { friends = api.friends(); showInvite = false })
    }
    for (friend in friends.orEmpty()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(friend.name, Modifier.weight(1f))
            when {
                record != null -> OutlinedButton(enabled = !actions.busy, onClick = {
                    actions.run { api.share(friend, record); actions.message = "${friend.name}님에게 기록을 공유했어요." }
                }) { Text("기록 공유") }
                live != null -> OutlinedButton(enabled = canStartLive && target == null,
                    onClick = { live.start(friend) }) { Text("내 위치 공유") }
                else -> TextButton(onClick = { onSelect(friend) }) { Text("공유 기록 보기") }
            }
        }
    }
    ActionStatus(actions)
}

@Composable
private fun FriendInvites(api: FriendSharingApi, actions: SharingActions, onConnected: suspend () -> Unit) {
    var invitation by remember { mutableStateOf<FriendInvite?>(null) }
    var entered by remember { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current
    LaunchedEffect(invitation) {
        invitation?.let {
            delay((it.expiresAt - System.currentTimeMillis()).coerceAtLeast(0))
            invitation = null
            actions.message = "초대 코드가 만료되었어요. 새 코드를 만들어 주세요."
        }
    }
    Text("친구 한 명에게 초대 코드를 보내거나, 친구가 보낸 코드를 입력하세요.")
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(enabled = !actions.busy, onClick = { actions.run { invitation = api.invite() } }) {
            Text(if (invitation == null) "초대 코드 만들기" else "새 코드 만들기")
        }
        invitation?.let { invite -> TextButton(onClick = {
            clipboard.setText(AnnotatedString(invite.code))
            actions.message = "초대 코드를 복사했어요."
        }) { Text("코드 복사") } }
    }
    invitation?.let { Text("${it.code} · ${formatRecordTime(it.expiresAt)}까지") }
    OutlinedTextField(entered, { entered = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        label = { Text("받은 초대 코드") }, trailingIcon = {
            TextButton(enabled = !actions.busy && entered.trim().length == 16, onClick = {
                actions.run { api.accept(entered); entered = ""; onConnected(); actions.message = "친구를 연결했어요." }
            }) { Text("수락") }
        })
}

@Composable
internal fun ActionStatus(actions: SharingActions) {
    if (actions.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (actions.message.isNotBlank()) Text(actions.message, style = MaterialTheme.typography.bodyMedium)
}
