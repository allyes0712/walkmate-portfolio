package com.example.chatagent.feature.walking.presentation.map

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.chatagent.feature.walking.presentation.map.WalkingActorLayer
import com.example.chatagent.feature.walking.presentation.map.WalkingActorPlacement
import com.example.chatagent.feature.history.domain.stay.SavedRouteMemoGroup
import com.example.chatagent.feature.sharing.FriendLocation
import com.example.chatagent.feature.history.presentation.map.engine.footprintMarker
import com.example.chatagent.designsystem.theme.mapFootprintColor
import com.example.chatagent.platform.map.engine.*
import com.google.android.gms.maps.model.LatLng as GoogleLatLng
import com.kakao.vectormap.GestureType
import com.kakao.vectormap.KakaoMap
import com.kakao.vectormap.KakaoMapReadyCallback
import com.kakao.vectormap.LatLng
import com.kakao.vectormap.MapLifeCycleCallback
import com.kakao.vectormap.MapView
import com.kakao.vectormap.PoiScale
import com.kakao.vectormap.camera.CameraAnimation
import com.kakao.vectormap.camera.CameraUpdateFactory
import com.kakao.vectormap.label.Label
import com.kakao.vectormap.label.LabelOptions
import com.kakao.vectormap.label.LabelLayerOptions
import com.kakao.vectormap.label.LabelStyle
import com.kakao.vectormap.label.LabelTextBuilder
import com.kakao.vectormap.label.LabelStyles
import com.kakao.vectormap.route.RouteLine
import com.kakao.vectormap.route.RouteLineOptions
import com.kakao.vectormap.route.RouteLinePattern
import com.kakao.vectormap.route.RouteLineSegment
import com.kakao.vectormap.route.RouteLineStyle
import com.kakao.vectormap.route.RouteLineStyles
import com.kakao.vectormap.route.RouteLineStylesSet
import kotlin.math.roundToInt

private const val TAG = "KakaoWalkingMap"
private const val INITIAL_ZOOM_LEVEL = 17
private const val ACTOR_LABEL_ID = "walking-rabbit"
private const val MEMO_LAYER_ID = "walking-route-memos"
private const val MEMO_STYLE_ID = "walking-route-memo-style"
private const val SELECTED_MEMO_STYLE_ID = "walking-selected-route-memo-style"
private const val DESTINATION_LAYER_ID = "walking-selected-destination"
private const val DESTINATION_STYLE_ID = "walking-selected-destination-style"
private const val FRIEND_LAYER_ID = "walking-friends"
private const val ROUTE_LINE_ID = "live-walking-route"
private const val GUIDE_LINE_ID = "saved-memo-route-guide"
private const val WALKING_MAP_TILT_DEGREES = 30.0

/** 새 선택마다 같은 친구 좌표로도 다시 이동할 수 있다. */
class FriendMapFocus(val position: GoogleLatLng)

/**
 * POI-rich Kakao map used only while a walk is active.
 * History/territory screens intentionally continue to use MapLibre.
 */
@Composable
fun KakaoWalkingMap(
    currentPosition: GoogleLatLng,
    hasAccurateLocation: Boolean,
    routePoints: List<GoogleLatLng>,
    bearingDegrees: Float,
    isMoving: Boolean,
    currentSpeedMps: Float,
    memoGroups: List<SavedRouteMemoGroup> = emptyList(),
    highlightedMemoGroup: SavedRouteMemoGroup? = null,
    onMemoClick: (SavedRouteMemoGroup) -> Unit = {},
    selectedCoordinate: GoogleLatLng? = null,
    onCoordinateClick: (GoogleLatLng) -> Unit = {},
    guidePoints: List<GoogleLatLng> = emptyList(),
    recenterRequestKey: Long = 0L,
    modifier: Modifier = Modifier,
    friendLocations: List<FriendLocation> = emptyList(),
    friendFocus: FriendMapFocus? = null
) {
    val unavailableReason = kakaoMapUnavailableReason()
    if (unavailableReason != null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(unavailableReason, modifier = Modifier.padding(16.dp))
        }
        return
    }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val accentColor = MaterialTheme.colorScheme.primary.toArgb()
    val friendColor = MaterialTheme.colorScheme.tertiary.toArgb()
    val footprintColor = mapFootprintColor(MaterialTheme.colorScheme.primary).toArgb()
    val trackingBitmap = remember { createTransparentTrackingBitmap() }
    val pawBitmap = remember(context) {
        context.assets.open("icons/paw.png").use(BitmapFactory::decodeStream)
    }
    val guideDashBitmap = remember(context, accentColor) {
        createGuideDashBitmap(context.resources.displayMetrics.density, accentColor)
    }
    val destinationBitmap = remember(context, accentColor) {
        createDestinationBitmap(context.resources.displayMetrics.density, accentColor)
    }
    val currentOnMemoClick by rememberUpdatedState(onMemoClick)
    val currentOnCoordinateClick by rememberUpdatedState(onCoordinateClick)
    val mapView = remember(context) { MapView(context) }

    var kakaoMap by remember { mutableStateOf<KakaoMap?>(null) }
    var actorLabel by remember { mutableStateOf<Label?>(null) }
    var routeLine by remember { mutableStateOf<RouteLine?>(null) }
    var guideLine by remember { mutableStateOf<RouteLine?>(null) }
    var mapErrorMessage by remember { mutableStateOf<String?>(null) }
    var isFollowingUser by remember(mapView) { mutableStateOf(true) }
    var lastHandledRecenterRequestKey by remember(mapView) { mutableLongStateOf(recenterRequestKey) }

    DisposableEffect(mapView, lifecycleOwner) {
        var isMapReady = false
        val observer = object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) {
                if (isMapReady) runCatching { mapView.resume() }
            }

            override fun onPause(owner: LifecycleOwner) {
                if (isMapReady) runCatching { mapView.pause() }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        mapView.start(
            object : MapLifeCycleCallback() {
                override fun onMapDestroy() {
                    Log.d(TAG, "Kakao map destroyed")
                    isMapReady = false
                    kakaoMap = null
                    actorLabel = null
                    routeLine = null
                    guideLine = null
                }

                override fun onMapError(error: Exception) {
                    Log.e(TAG, "Kakao map failed to start", error)
                    mapErrorMessage = "지도를 불러오지 못했어요\nKakao 앱 키·패키지·키 해시 설정을 확인해주세요"
                }
            },
            object : KakaoMapReadyCallback() {
                override fun getPosition(): LatLng = currentPosition.toKakaoLatLng()

                override fun getZoomLevel(): Int = INITIAL_ZOOM_LEVEL

                override fun onMapReady(map: KakaoMap) {
                    Log.d(TAG, "Kakao map ready")
                    isMapReady = true
                    mapErrorMessage = null
                    if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                        runCatching { mapView.resume() }
                    }
                    map.setPoiVisible(true)
                    map.setPoiClickable(true)
                    map.setOnMapClickListener { _, coordinate, _, _ ->
                        isFollowingUser = false
                        currentOnCoordinateClick(GoogleLatLng(coordinate.latitude, coordinate.longitude))
                    }
                    map.setOnLabelClickListener { _, layer, label ->
                        val group = label.tag as? SavedRouteMemoGroup
                        if (layer.layerId == MEMO_LAYER_ID && group != null) {
                            isFollowingUser = false
                            currentOnMemoClick(group)
                            true
                        } else {
                            false
                        }
                    }
                    map.setOnCameraMoveStartListener { _, gesture ->
                        if (gesture != GestureType.Unknown) isFollowingUser = false
                    }
                    map.setPoiScale(PoiScale.REGULAR)
                    map.setGestureEnable(GestureType.Tilt, false)
                    map.moveCamera(
                        CameraUpdateFactory.tiltTo(Math.toRadians(WALKING_MAP_TILT_DEGREES))
                    )

                    val labelManager = map.labelManager ?: return
                    val labelLayer = labelManager.layer ?: return
                    val styles = labelManager.addLabelStyles(
                        LabelStyles.from(
                            "walking-rabbit-style",
                            LabelStyle.from(trackingBitmap)
                                .setApplyDpScale(false)
                                .setAnchorPoint(0.5f, 0.5f)
                        )
                    )
                    val label = labelLayer.addLabel(
                        LabelOptions.from(ACTOR_LABEL_ID, currentPosition.toKakaoLatLng())
                            .setStyles(styles)
                            .setVisible(hasAccurateLocation)
                    )
                    kakaoMap = map
                    actorLabel = label
                }
            }
        )

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.finish()
        }
    }

    LaunchedEffect(actorLabel, currentPosition, hasAccurateLocation, bearingDegrees) {
        actorLabel?.apply {
            show(hasAccurateLocation, 180)
            if (hasAccurateLocation) {
                moveTo(currentPosition.toKakaoLatLng(), 450)
                rotateTo(bearingDegrees, 300)
            }
        }
    }

    LaunchedEffect(kakaoMap, hasAccurateLocation, currentPosition, bearingDegrees, isFollowingUser) {
        val map = kakaoMap ?: return@LaunchedEffect
        if (hasAccurateLocation && isFollowingUser) {
            val zoom = runCatching { map.cameraPosition?.zoomLevel }.getOrNull() ?: INITIAL_ZOOM_LEVEL
            map.moveCamera(
                CameraUpdateFactory.newCenterPosition(
                    currentPosition.toKakaoLatLng(),
                    zoom
                )
            )
            map.moveCamera(
                CameraUpdateFactory.rotateTo(
                    Math.toRadians(-(bearingDegrees.takeIf(Float::isFinite) ?: 0f).toDouble())
                )
            )
            map.moveCamera(
                CameraUpdateFactory.tiltTo(Math.toRadians(WALKING_MAP_TILT_DEGREES))
            )
        }
    }

    LaunchedEffect(kakaoMap, recenterRequestKey, hasAccurateLocation) {
        val map = kakaoMap ?: return@LaunchedEffect
        if (recenterRequestKey != lastHandledRecenterRequestKey && hasAccurateLocation) {
            lastHandledRecenterRequestKey = recenterRequestKey
            isFollowingUser = true
            val zoom = runCatching { map.cameraPosition?.zoomLevel }
                .getOrNull()
                ?: INITIAL_ZOOM_LEVEL
            map.moveCamera(
                CameraUpdateFactory.newCenterPosition(currentPosition.toKakaoLatLng(), zoom)
            )
            map.moveCamera(
                CameraUpdateFactory.tiltTo(Math.toRadians(WALKING_MAP_TILT_DEGREES))
            )
            // Recentering resumes heading-up tracking, including after a manual map gesture.
            map.moveCamera(CameraUpdateFactory.rotateTo(
                Math.toRadians(-(bearingDegrees.takeIf(Float::isFinite) ?: 0f).toDouble())
            ))
        }
    }

    LaunchedEffect(kakaoMap, friendLocations, friendColor) {
        val manager = kakaoMap?.labelManager ?: return@LaunchedEffect
        val layer = manager.getLayer(FRIEND_LAYER_ID) ?: manager.addLayer(
            LabelLayerOptions.from(FRIEND_LAYER_ID).setZOrder(10_005).setClickable(false)
        ) ?: return@LaunchedEffect
        // 서버가 현재 허용한 좌표로 교체해 공유 해제·만료된 친구 핀을 제거한다.
        layer.removeAll()
        if (friendLocations.isEmpty()) return@LaunchedEffect
        val styleId = "friend-pin-$friendColor"
        val styles = manager.getLabelStyles(styleId) ?: manager.addLabelStyles(LabelStyles.from(styleId,
            LabelStyle.from(createDestinationBitmap(context.resources.displayMetrics.density, friendColor))
                .setApplyDpScale(false).setAnchorPoint(0.5f, 1f).setTextStyles(14, Color.BLACK, 2, Color.WHITE)))
        friendLocations.forEach { pin ->
            layer.addLabel(LabelOptions.from(pin.friend.id, pin.position.toKakaoLatLng())
                .setStyles(styles).setTexts(LabelTextBuilder().setTexts(pin.friend.name)))
        }
    }

    LaunchedEffect(kakaoMap, friendFocus) {
        val map = kakaoMap ?: return@LaunchedEffect
        val focus = friendFocus ?: return@LaunchedEffect
        isFollowingUser = false
        map.moveCamera(CameraUpdateFactory.newCenterPosition(focus.position.toKakaoLatLng(), INITIAL_ZOOM_LEVEL),
            CameraAnimation.from(350))
    }

    LaunchedEffect(kakaoMap, routePoints, accentColor) {
        val map = kakaoMap ?: return@LaunchedEffect
        routeLine = updateRouteLine(
            map = map,
            currentLine = routeLine,
            points = routePoints,
            color = accentColor
        )
    }

    LaunchedEffect(kakaoMap, guidePoints, guideDashBitmap) {
        val map = kakaoMap ?: return@LaunchedEffect
        guideLine = updateGuideLine(
            map = map,
            currentLine = guideLine,
            points = guidePoints,
            bitmap = guideDashBitmap,
            density = context.resources.displayMetrics.density
        )
    }

    LaunchedEffect(kakaoMap, memoGroups, pawBitmap, footprintColor, highlightedMemoGroup) {
        val map = kakaoMap ?: return@LaunchedEffect
        val manager = map.labelManager ?: return@LaunchedEffect
        val layer = manager.getLayer(MEMO_LAYER_ID)
            ?: manager.addLayer(
                LabelLayerOptions.from(MEMO_LAYER_ID)
                    .setZOrder(10_002)
                    .setClickable(true)
            ) ?: return@LaunchedEffect
        layer.removeAll()
        if (memoGroups.isEmpty()) return@LaunchedEffect

        val normalStyleId = "$MEMO_STYLE_ID-$footprintColor"
        val selectedStyleId = "$SELECTED_MEMO_STYLE_ID-$footprintColor"
        val density = context.resources.displayMetrics.density
        val normalStyles = manager.getLabelStyles(normalStyleId)
            ?: manager.addLabelStyles(createMemoStyles(normalStyleId, pawBitmap, footprintColor, density, false))
        val selectedStyles = manager.getLabelStyles(selectedStyleId)
            ?: manager.addLabelStyles(createMemoStyles(selectedStyleId, pawBitmap, footprintColor, density, true))
        val highlightedKey = highlightedMemoGroup?.entries?.firstOrNull()?.let { it.recordId to it.memo.id }
        memoGroups.forEachIndexed { index, group ->
            val isHighlighted = highlightedKey != null && group.entries.any {
                (it.recordId to it.memo.id) == highlightedKey
            }
            layer.addLabel(
                LabelOptions.from("walking-memo-$index", group.position.toKakaoLatLng())
                    .setStyles(if (isHighlighted) selectedStyles else normalStyles)
                    .setClickable(true)
                    .setTag(group)
            )
        }
    }

    LaunchedEffect(kakaoMap, highlightedMemoGroup) {
        val map = kakaoMap ?: return@LaunchedEffect
        val group = highlightedMemoGroup ?: return@LaunchedEffect
        val zoom = maxOf(map.cameraPosition?.zoomLevel ?: INITIAL_ZOOM_LEVEL, 19)
        map.moveCamera(
            CameraUpdateFactory.newCenterPosition(group.position.toKakaoLatLng(), zoom),
            CameraAnimation.from(350)
        )
    }

    LaunchedEffect(kakaoMap, selectedCoordinate, destinationBitmap) {
        val map = kakaoMap ?: return@LaunchedEffect
        val manager = map.labelManager ?: return@LaunchedEffect
        val layer = manager.getLayer(DESTINATION_LAYER_ID)
            ?: manager.addLayer(
                LabelLayerOptions.from(DESTINATION_LAYER_ID)
                    .setZOrder(10_004)
                    .setClickable(false)
            ) ?: return@LaunchedEffect
        layer.removeAll()
        val position = selectedCoordinate ?: return@LaunchedEffect
        val styles = manager.getLabelStyles(DESTINATION_STYLE_ID)
            ?: manager.addLabelStyles(
                LabelStyles.from(
                    DESTINATION_STYLE_ID,
                    LabelStyle.from(destinationBitmap)
                        .setApplyDpScale(false)
                        .setAnchorPoint(0.5f, 1f)
                )
            )
        layer.addLabel(
            LabelOptions.from("walking-destination", position.toKakaoLatLng())
                .setStyles(styles)
                .setClickable(false)
        )
    }

    Box(modifier = modifier) {
        AndroidView(
            factory = { mapView },
            update = { view ->
                if (
                    kakaoMap != null &&
                    lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                    runCatching { view.isPaused }.getOrDefault(false)
                ) {
                    view.resume()
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        val readyMap = kakaoMap
        if (readyMap != null && hasAccurateLocation) {
            // MapLibre 기록 지도와 동일한 전체 화면 3D 레이어를 사용한다.
            // 지도 카메라와 위치 투영을 프레임마다 맞춰 패닝 중에도 토끼가 지면에 붙어 보인다.
            WalkingActorLayer(
                currentPosition = currentPosition,
                mapViewProvider = { mapView },
                mapCameraProvider = {
                    runCatching { readyMap.cameraPosition }.getOrNull()?.let { camera ->
                        MapLibreCameraSnapshot(
                            zoom = camera.zoomLevel.toFloat(),
                            bearing = Math.toDegrees(camera.rotationAngle).toFloat(),
                            tilt = Math.toDegrees(camera.tiltAngle).toFloat()
                        )
                    }
                },
                toScreenLocation = { position ->
                    runCatching {
                        readyMap.toScreenPoint(position.toKakaoLatLng())
                    }.getOrNull()?.let { point ->
                        PointF(point.x.toFloat(), point.y.toFloat())
                    }
                },
                plantPoints = emptyList(),
                selectedPointIds = emptySet(),
                synchronizeMapCamera = false,
                actorPlacement = WalkingActorPlacement.CURRENT_POSITION,
                actorBearingDegrees = bearingDegrees,
                actorWalking = isMoving && currentSpeedMps >= 0.15f,
                actorScale = 0.18f,
                onPlantClick = {},
                modifier = Modifier.fillMaxSize()
            )
        }

        if (kakaoMap == null && mapErrorMessage == null) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
        mapErrorMessage?.let { message ->
            Text(
                text = message,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

private fun updateRouteLine(
    map: KakaoMap,
    currentLine: RouteLine?,
    points: List<GoogleLatLng>,
    color: Int
): RouteLine? {
    if (points.size < 2) {
        currentLine?.remove()
        return null
    }

    val style = RouteLineStyles.from(
        RouteLineStyle.from(10f, color, 3f, Color.WHITE)
    )
    val segment = RouteLineSegment.from(points.map(GoogleLatLng::toKakaoLatLng), style)

    if (currentLine != null) {
        currentLine.changeSegments(segment)
        currentLine.changeStyle(style)
        return currentLine
    }

    val styleSet = RouteLineStylesSet.from("walking-route-style", style)
    val routeLayer = map.routeLineManager?.layer ?: return null
    return routeLayer.addRouteLine(
        RouteLineOptions.from(ROUTE_LINE_ID, segment)
            .setStylesSet(styleSet)
            .setZOrder(10_001)
    )
}

private fun updateGuideLine(
    map: KakaoMap,
    currentLine: RouteLine?,
    points: List<GoogleLatLng>,
    bitmap: Bitmap,
    density: Float
): RouteLine? {
    if (points.size < 2) {
        currentLine?.remove()
        return null
    }
    val style = RouteLineStyles.from(
        RouteLineStyle.from(
            2f * density,
            Color.TRANSPARENT,
            RouteLinePattern.from(bitmap, 9f * density)
        )
    )
    val segment = RouteLineSegment.from(points.map(GoogleLatLng::toKakaoLatLng), style)
    if (currentLine != null) {
        currentLine.changeSegments(segment)
        currentLine.changeStyle(style)
        return currentLine
    }
    val layer = map.routeLineManager?.layer ?: return null
    return layer.addRouteLine(
        RouteLineOptions.from(GUIDE_LINE_ID, segment)
            .setStylesSet(RouteLineStylesSet.from("saved-memo-guide-style", style))
            .setZOrder(10_003)
    )
}

private fun createMemoStyles(
    id: String,
    pawBitmap: Bitmap,
    color: Int,
    density: Float,
    highlighted: Boolean
): LabelStyles {
    val sizes = if (highlighted) listOf(20, 25, 32, 40, 46) else listOf(12, 16, 22, 27, 32)
    val levels = listOf(0, 15, 17, 19, 21)
    val styles = levels.mapIndexed { index, level ->
        LabelStyle.from(createMemoBitmap(pawBitmap, color, density, sizes[index], highlighted))
            .setApplyDpScale(false)
            .setAnchorPoint(0.5f, 0.5f)
            .setZoomLevel(level)
    }
    return LabelStyles.from(id, styles)
}

private fun createMemoBitmap(
    pawBitmap: Bitmap,
    color: Int,
    density: Float,
    sizeDp: Int,
    highlighted: Boolean
): Bitmap {
    val sizePx = (sizeDp * density).roundToInt().coerceAtLeast(1)
    val marker = footprintMarker(density, pawBitmap, color, Color.WHITE)
    if (!highlighted) return Bitmap.createScaledBitmap(marker, sizePx, sizePx, true)
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val center = sizePx / 2f
    val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = Color.argb(85, Color.red(color), Color.green(color), Color.blue(color)) }
    canvas.drawCircle(center, center, center, halo)
    val innerSize = (sizePx * 0.78f).roundToInt()
    val innerMarker = Bitmap.createScaledBitmap(marker, innerSize, innerSize, true)
    canvas.drawBitmap(innerMarker, (sizePx - innerSize) / 2f, (sizePx - innerSize) / 2f, null)
    return bitmap
}

private fun createGuideDashBitmap(density: Float, color: Int): Bitmap {
    val width = (12f * density).toInt().coerceAtLeast(12)
    val height = (5f * density).toInt().coerceAtLeast(5)
    return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        val radius = height / 2f
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), radius, radius, paint)
    }
}

private fun createDestinationBitmap(density: Float, color: Int): Bitmap {
    val size = (36f * density).toInt().coerceAtLeast(36)
    return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { bitmap ->
        val canvas = Canvas(bitmap)
        canvas.scale(size / 36f, size / 36f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        canvas.drawCircle(18f, 14f, 10f, paint)
        canvas.drawRoundRect(16f, 14f, 20f, 32f, 2f, 2f, paint)
        paint.color = Color.WHITE
        canvas.drawCircle(18f, 14f, 4f, paint)
    }
}

private fun GoogleLatLng.toKakaoLatLng(): LatLng = LatLng.from(latitude, longitude)

private fun createTransparentTrackingBitmap(): Bitmap =
    Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
