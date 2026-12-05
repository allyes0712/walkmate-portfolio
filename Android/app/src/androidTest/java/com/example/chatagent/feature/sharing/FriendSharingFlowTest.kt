package com.example.chatagent.feature.sharing

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.walking.domain.LiveWalkFix
import com.example.chatagent.feature.walking.domain.WalkState
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.UUID

class FriendSharingFlowTest {
    @get:Rule val compose = createComposeRule()

    @Test fun androidFriendsShareRecordAndSeeLiveChangesOverHttp() {
        val url = InstrumentationRegistry.getArguments().getString("walkSharingTestUrl")
        assumeTrue("로컬 테스트 서버 주소가 필요합니다.", url?.startsWith("http://127.0.0.1:") == true)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        // Separate installation credentials and synthetic coordinates keep all test data isolated.
        val root = File(context.cacheDir, "friends-test-${UUID.randomUUID()}")
        fun device(name: String): Context = object : ContextWrapper(context) {
            override fun getNoBackupFilesDir() = File(root, name).apply { mkdirs() }
        }
        val sender = FriendSharingApi(device("sender"), url!!)
        val receiver = FriendSharingApi(device("receiver"), url)
        val point = LatLng(37.5, 127.0)
        val record = HistoryItem(id = "legacy/route", isWalkRecord = true, routePoints = listOf(point, LatLng(37.6, 127.1)),
            walkDistanceMeters = 150f, walkDurationSeconds = 100, note = "비공개 메모")
        var viewReceiver by mutableStateOf(false)
        var focused: FriendLocation? = null
        try {
            runBlocking {
                sender.register("보낸 사람")
                receiver.register("받는 사람")
                receiver.accept(sender.invite().code)
            }
            compose.setContent {
                MaterialTheme {
                    if (viewReceiver) {
                        val scope = rememberCoroutineScope()
                        val live = remember { LiveWalkSharing(receiver, MutableStateFlow(WalkState()), {}, scope) }
                        val feed = rememberFriendLocations(receiver, enabled = true)
                        FriendSharingSheet(receiver, onDismiss = {}, live = live, feed = feed, onLocate = { focused = it })
                    } else FriendSharingSheet(sender, onDismiss = {}, record = record)
                }
            }
            compose.waitUntil(10_000) { compose.onAllNodesWithText("기록 공유").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("기록 공유").performScrollTo().performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText("받는 사람님에게 기록을 공유했어요.").fetchSemanticsNodes().isNotEmpty()
            }
            val from = runBlocking { receiver.friends().single() }
            val to = runBlocking { sender.friends().single() }
            val shared = runBlocking { receiver.walks(from).single() }
            compose.runOnIdle { viewReceiver = true }
            val session = runBlocking {
                assertEquals(record.routePoints, receiver.route(from, shared))
                // Re-opening the Android client after process loss must reuse the same identity.
                assertEquals(from, FriendSharingApi(device("receiver"), url).friends().single())
                val empty = receiver.locations(null)
                val update = async { receiver.locations(empty.cursor) }
                val session = sender.open(to)
                sender.publish(session, LiveWalkFix(point, System.currentTimeMillis()))
                val snapshot = update.await()
                assertEquals(point, snapshot.locations.single().position)
                assertEquals(from, snapshot.locations.single().friend)
                session
            }
            val locate = "보낸 사람님 지도에서 보기"
            compose.waitUntil(10_000) { compose.onAllNodesWithText(locate).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(locate).performScrollTo().performClick()
            compose.runOnIdle { assertEquals(point, focused?.position) }
            runBlocking {
                sender.close(session)
                assertTrue(receiver.locations(null).locations.isEmpty())
                sender.revoke(to, shared)
                assertTrue(receiver.walks(from).isEmpty())
                receiver.remove(from)
                assertTrue(sender.friends().isEmpty())
            }
            compose.waitUntil(10_000) { compose.onAllNodesWithText(locate).fetchSemanticsNodes().isEmpty() }
        } finally {
            root.deleteRecursively()
        }
    }
}
