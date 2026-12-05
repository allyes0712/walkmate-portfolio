package com.example.chatagent.feature.walking.presentation

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.People
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.chatagent.feature.history.data.HistoryRepository
import com.example.chatagent.feature.sharing.FriendSharingApi
import com.example.chatagent.feature.sharing.FriendSharingSheet
import com.example.chatagent.feature.sharing.LiveWalkSharing
import com.example.chatagent.feature.sharing.rememberFriendLocations
import com.example.chatagent.feature.sharing.shareableWalkId
import com.example.chatagent.feature.walking.presentation.map.FriendMapFocus
import com.example.chatagent.feature.walking.application.WalkSessionCoordinator
import com.example.chatagent.feature.walking.data.WalkTracker
import com.example.chatagent.feature.walking.domain.DailyColorFind
import com.example.chatagent.feature.walking.presentation.components.ActiveWalkInfoPanel
import com.example.chatagent.feature.walking.presentation.components.ActiveWalkSideControls
import com.example.chatagent.platform.weather.WeatherInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Live walk UI. The navigation host selects HomeScreen again when the session ends. */
@Composable
internal fun ActiveWalkScreen(
    historyRepository: HistoryRepository,
    walkTracker: WalkTracker,
    friendSharing: FriendSharingApi,
    liveSharing: LiveWalkSharing,
    dateString: String,
    weather: WeatherInfo?,
    isWeatherLoading: Boolean,
    weatherStatusMessage: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val walkState by walkTracker.state.collectAsState()
    val todayColor by DailyColorFind.color.collectAsState()
    val coroutineScope = rememberCoroutineScope()
    var recenterRequestKey by remember { mutableLongStateOf(0L) }
    var guideRequestKey by remember { mutableLongStateOf(0L) }
    var guideButtonStops by remember { mutableStateOf(false) }
    var showFriends by remember { mutableStateOf(false) }
    var friendFocus by remember { mutableStateOf<FriendMapFocus?>(null) }
    val profile by friendSharing.profile.collectAsState()
    val target by liveSharing.target.collectAsState()
    val liveStatus by liveSharing.message.collectAsState()
    val canShare = walkState.shareableWalkId != null
    val friendFeed = rememberFriendLocations(friendSharing, canShare && profile != null)
    val photoCapture = rememberWalkingPhotoCaptureState(walkState.currentPosition, walkTracker::checkpointNow)

    fun finishActiveWalk() {
        coroutineScope.launch {
            val savedRecord = try {
                WalkSessionCoordinator.finishAndSaveWalk(context, historyRepository, walkTracker)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Toast.makeText(context, "산책 저장에 실패했습니다. 다시 종료해 주세요.", Toast.LENGTH_LONG).show()
                return@launch
            }
            if (savedRecord != null) {
                Toast.makeText(context, "산책 기록을 저장했습니다", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Box(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        WalkingView(
            walkTracker = walkTracker,
            historyRepository = historyRepository,
            recenterRequestKey = recenterRequestKey,
            guideRequestKey = guideRequestKey,
            friendLocations = friendFeed.locations,
            friendFocus = friendFocus,
            onGuideButtonModeChange = { guideButtonStops = it },
            modifier = Modifier.fillMaxSize(),
        )
        Column(
            modifier = Modifier.fillMaxWidth().wrapContentHeight()
                .padding(start = 20.dp, end = 20.dp, top = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ActiveWalkInfoPanel(
                dateString = dateString,
                weather = weather,
                isWeatherLoading = isWeatherLoading,
                weatherStatusMessage = weatherStatusMessage,
                walkState = walkState,
            )
            FilledTonalButton(onClick = { showFriends = true }) {
                Icon(Icons.Default.People, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(target?.let { "${it.friend.name}님 · $liveStatus" } ?:
                    if (friendFeed.locations.isEmpty()) "친구 위치" else "친구 위치 ${friendFeed.locations.size}명")
            }
        }
        ActiveWalkSideControls(
            hasPhoto = walkState.activePhoto != null,
            isSavingPhoto = photoCapture.isSavingPhoto,
            findColor = todayColor,
            onTakePhoto = photoCapture::launchCamera,
            onAddOrEditPhoto = {
                val photo = walkState.activePhoto
                if (photo == null) photoCapture.launchGallery()
                else photoCapture.editActivePhoto(photo)
            },
            onRecenter = {
                friendFocus = null
                walkTracker.startListeningLocation()
                recenterRequestKey++
            },
            onStopWalk = ::finishActiveWalk,
            onFindRoute = { guideRequestKey++ },
            guideButtonStops = guideButtonStops,
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 16.dp),
        )
    }
    if (showFriends) FriendSharingSheet(
        api = friendSharing, live = liveSharing, canStartLive = canShare, feed = friendFeed,
        onDismiss = { showFriends = false },
        onLocate = { pin -> friendFocus = FriendMapFocus(pin.position); showFriends = false }
    )
    WalkingPhotoColorDialog(
        photoCaptureState = photoCapture,
        activeWalkPhoto = walkState.activePhoto,
        walkTracker = walkTracker,
    )
}
