package com.example.chatagent.feature.sharing

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal data class FriendLocationFeed(val locations: List<FriendLocation> = emptyList(), val message: String = "")

/** 지도에 보이는 동안 변경 통지를 기다린다. 통신이 지연되어도 만료된 핀은 기기에서 지운다. */
@Composable
internal fun rememberFriendLocations(api: FriendSharingApi, enabled: Boolean): FriendLocationFeed {
    val owner = LocalLifecycleOwner.current
    var feed by remember(api, enabled) { mutableStateOf(FriendLocationFeed()) }
    LaunchedEffect(api, enabled, owner) {
        if (!enabled) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var cursor: String? = null
            var expiry: Job? = null
            try {
                while (isActive) {
                    try {
                        val snapshot = api.locations(cursor)
                        cursor = snapshot.cursor
                        expiry?.cancel()
                        feed = FriendLocationFeed(snapshot.locations)
                        expiry = launch {
                            while (feed.locations.isNotEmpty()) {
                                val deadline = feed.locations.minOf { it.validUntilElapsed }
                                delay((deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0))
                                feed = feed.copy(locations = feed.locations.filter { it.validUntilElapsed > SystemClock.elapsedRealtime() })
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        expiry?.cancel()
                        cursor = null
                        feed = FriendLocationFeed(message = "친구 위치를 불러오지 못했어요. 다시 연결하고 있어요.")
                        delay(3_000)
                    }
                }
            } finally {
                expiry?.cancel()
                feed = FriendLocationFeed()
            }
        }
    }
    return feed
}
