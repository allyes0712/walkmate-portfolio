package com.example.chatagent.designsystem.components

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Choreographer
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.TextureView
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.chatagent.platform.rendering3d.engine.FilamentRenderer
import com.example.chatagent.platform.rendering3d.engine.Scene3D

private class TouchPassthroughTextureView(context: android.content.Context) : TextureView(context) {
    var forwardTouchesToUnderlyingView: Boolean = true
    var touchEnabled: Boolean = true
    var longPressEnabled: Boolean = true
    var hitTest: ((Float, Float) -> Boolean)? = null
    var longPressHitTest: ((Float, Float) -> Boolean)? = null
    var underlyingMapViewProvider: (() -> View?)? = null

    var onLongPressAction: ((Float, Float) -> Unit)? = null
    var onTapAction: ((Float, Float) -> Unit)? = null
    var onTouchMoveAction: ((Float, Float, Float, Float) -> Unit)? = null
    var onTouchUpAction: ((Float, Float, Float, Float) -> Unit)? = null

    private var isHandlingCurrentGesture = false
    private var isDuckGrabbed = false
    private var isLongPressCancelled = false
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var downTime = 0L
    private var velocityTracker: VelocityTracker? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()

    private fun getTargetMapView(): View? {
        if (!forwardTouchesToUnderlyingView) return null
        underlyingMapViewProvider?.invoke()?.let { return it }
        val p = parent as? ViewGroup ?: return null
        for (i in 0 until p.childCount) {
            val child = p.getChildAt(i)
            if (child !== this && child is ViewGroup) {
                return child
            }
        }
        return null
    }

    private val longPressRunnable = Runnable {
        val acceptsLongPress = longPressHitTest?.invoke(downX, downY) ?: true
        if (!isLongPressCancelled && isHandlingCurrentGesture && acceptsLongPress) {
            isDuckGrabbed = true

            // Cancel any pending gesture on underlying MapView so it drops touch handling
            val cancelEvent = MotionEvent.obtain(
                downTime,
                SystemClock.uptimeMillis(),
                MotionEvent.ACTION_CANCEL,
                downX, downY, 0
            )
            getTargetMapView()?.dispatchTouchEvent(cancelEvent)
            cancelEvent.recycle()

            // Vibrate haptically so user immediately feels "Duck Grabbed!"
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)

            // Trigger duck grab mode in 3D scene
            onLongPressAction?.invoke(downX, downY)
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent?): Boolean {
        if (!touchEnabled || event == null) return false

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val hit = hitTest?.invoke(event.x, event.y) ?: false
                isHandlingCurrentGesture = hit
                if (!hit) {
                    // Not touching duck or plant - pass directly to underlying MapView
                    return false
                }

                downX = event.x
                downY = event.y
                lastX = event.x
                lastY = event.y
                downTime = SystemClock.uptimeMillis()
                isDuckGrabbed = false
                isLongPressCancelled = false

                if (velocityTracker == null) {
                    velocityTracker = VelocityTracker.obtain()
                } else {
                    velocityTracker?.clear()
                }
                velocityTracker?.addMovement(event)

                // Forward ACTION_DOWN to underlying MapView in case user pinches or pans
                getTargetMapView()?.dispatchTouchEvent(event)

                // Schedule long press (320ms) to initiate duck fling/throw
                mainHandler.removeCallbacks(longPressRunnable)
                if (longPressEnabled) mainHandler.postDelayed(longPressRunnable, 320L)
                return true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                // Multi-touch detected (e.g. 2-finger pinch-to-zoom!)
                // Immediately cancel long-press and yield gesture entirely to MapView
                mainHandler.removeCallbacks(longPressRunnable)
                isLongPressCancelled = true
                if (isDuckGrabbed) {
                    isDuckGrabbed = false
                    onTouchUpAction?.invoke(lastX, lastY, 0f, 0f)
                }
                getTargetMapView()?.dispatchTouchEvent(event)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!isHandlingCurrentGesture) return false

                val dx = event.x - downX
                val dy = event.y - downY

                if (!isDuckGrabbed) {
                    if (!isLongPressCancelled && Math.hypot(dx.toDouble(), dy.toDouble()) > touchSlop) {
                        // User moved finger before 320ms: user is panning the map!
                        mainHandler.removeCallbacks(longPressRunnable)
                        isLongPressCancelled = true
                    }
                    // Forward move event to MapView so map pans / zooms smoothly
                    getTargetMapView()?.dispatchTouchEvent(event)
                } else {
                    // Duck is grabbed! Track velocity and move duck in 3D space
                    velocityTracker?.addMovement(event)
                    val stepDx = event.x - lastX
                    val stepDy = event.y - lastY
                    onTouchMoveAction?.invoke(event.x, event.y, stepDx, stepDy)
                }

                lastX = event.x
                lastY = event.y
                return true
            }

            MotionEvent.ACTION_UP -> {
                if (!isHandlingCurrentGesture) return false
                mainHandler.removeCallbacks(longPressRunnable)

                if (isDuckGrabbed) {
                    // Fling duck with release velocity
                    velocityTracker?.addMovement(event)
                    velocityTracker?.computeCurrentVelocity(1000)
                    val velX = velocityTracker?.xVelocity ?: 0f
                    val velY = velocityTracker?.yVelocity ?: 0f
                    onTouchUpAction?.invoke(event.x, event.y, velX, velY)
                    isDuckGrabbed = false
                } else {
                    val dx = event.x - downX
                    val dy = event.y - downY
                    if (!isLongPressCancelled && Math.hypot(dx.toDouble(), dy.toDouble()) <= touchSlop) {
                        // Quick tap on duck or plant
                        // Cancel MapView gesture so map doesn't trigger map click
                        val cancelEvent = MotionEvent.obtain(
                            downTime,
                            SystemClock.uptimeMillis(),
                            MotionEvent.ACTION_CANCEL,
                            event.x, event.y, 0
                        )
                        getTargetMapView()?.dispatchTouchEvent(cancelEvent)
                        cancelEvent.recycle()

                        onTapAction?.invoke(event.x, event.y)
                    } else {
                        // Forward UP to MapView
                        getTargetMapView()?.dispatchTouchEvent(event)
                    }
                }

                velocityTracker?.recycle()
                velocityTracker = null
                isHandlingCurrentGesture = false
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                if (!isHandlingCurrentGesture) return false
                mainHandler.removeCallbacks(longPressRunnable)
                if (isDuckGrabbed) {
                    onTouchUpAction?.invoke(event.x, event.y, 0f, 0f)
                    isDuckGrabbed = false
                }
                getTargetMapView()?.dispatchTouchEvent(event)
                velocityTracker?.recycle()
                velocityTracker = null
                isHandlingCurrentGesture = false
                return true
            }

            else -> {
                if (!isHandlingCurrentGesture) return false
                if (!isDuckGrabbed) {
                    getTargetMapView()?.dispatchTouchEvent(event)
                }
                return true
            }
        }
    }
}

@SuppressLint("ClickableViewAccessibility")
@Composable
fun FilamentView(
    modifier: Modifier = Modifier,
    renderingEnabled: Boolean = true,
    enableTouch: Boolean = true,
    enableLongPress: Boolean = true,
    forwardTouchesToUnderlyingView: Boolean = true,
    mapViewProvider: (() -> View?)? = null,
    hitTest: ((Float, Float) -> Boolean)? = null,
    longPressHitTest: ((Float, Float) -> Boolean)? = null,
    dispatchTapToScene: Boolean = true,
    onLongPress: ((Float, Float) -> Unit)? = null,
    onTap: ((Float, Float) -> Unit)? = null,
    onPickedEntity: ((Int) -> Unit)? = null,
    onPreRender: ((width: Int, height: Int) -> Unit)? = null,
    sceneFactory: () -> Scene3D
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val scene3D = remember { sceneFactory() }
    val renderer = remember { FilamentRenderer(scene3D) }
    val currentOnPreRender by rememberUpdatedState(onPreRender)
    val currentHitTest by rememberUpdatedState(hitTest)
    val currentLongPressHitTest by rememberUpdatedState(longPressHitTest)
    val currentDispatchTapToScene by rememberUpdatedState(dispatchTapToScene)
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnPickedEntity by rememberUpdatedState(onPickedEntity)
    val currentMapViewProvider by rememberUpdatedState(mapViewProvider)

    AndroidView(
        factory = { ctx ->
            TouchPassthroughTextureView(ctx).apply {
                this.forwardTouchesToUnderlyingView = forwardTouchesToUnderlyingView
                touchEnabled = enableTouch
                longPressEnabled = enableLongPress
                this.hitTest = { x, y -> currentHitTest?.invoke(x, y) ?: false }
                this.longPressHitTest = { x, y ->
                    currentLongPressHitTest?.invoke(x, y)
                        ?: currentHitTest?.invoke(x, y)
                        ?: false
                }
                this.underlyingMapViewProvider = currentMapViewProvider
                this.onLongPressAction = { x, y ->
                    renderer.onLongPress(x, y)
                    currentOnLongPress?.invoke(x, y)
                }
                this.onTapAction = { x, y ->
                    if (currentDispatchTapToScene) renderer.onTap(x, y)
                    currentOnTap?.invoke(x, y)
                    if (currentOnPickedEntity != null) {
                        renderer.pick(x, y) { entity -> currentOnPickedEntity?.invoke(entity) }
                    }
                }
                this.onTouchMoveAction = { x, y, dx, dy ->
                    renderer.onTouchMove(x, y, dx, dy)
                }
                this.onTouchUpAction = { x, y, vx, vy ->
                    renderer.onTouchUp(x, y, vx, vy)
                }
                isOpaque = false

                var initialized = false

                addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
                    if (!initialized && view.width > 0 && view.height > 0) {
                        initialized = true
                        renderer.init(ctx, this)
                    }
                }
            }
        },
        update = { view ->
            (view as? TouchPassthroughTextureView)?.let { tv ->
                tv.forwardTouchesToUnderlyingView = forwardTouchesToUnderlyingView
                tv.touchEnabled = enableTouch
                tv.longPressEnabled = enableLongPress
                tv.hitTest = { x, y -> currentHitTest?.invoke(x, y) ?: false }
                tv.longPressHitTest = { x, y ->
                    currentLongPressHitTest?.invoke(x, y)
                        ?: currentHitTest?.invoke(x, y)
                        ?: false
                }
                tv.underlyingMapViewProvider = currentMapViewProvider
                tv.onLongPressAction = { x, y ->
                    renderer.onLongPress(x, y)
                    currentOnLongPress?.invoke(x, y)
                }
                tv.onTapAction = { x, y ->
                    if (currentDispatchTapToScene) renderer.onTap(x, y)
                    currentOnTap?.invoke(x, y)
                    if (currentOnPickedEntity != null) {
                        renderer.pick(x, y) { entity -> currentOnPickedEntity?.invoke(entity) }
                    }
                }
                tv.onTouchMoveAction = { x, y, dx, dy ->
                    renderer.onTouchMove(x, y, dx, dy)
                }
                tv.onTouchUpAction = { x, y, vx, vy ->
                    renderer.onTouchUp(x, y, vx, vy)
                }
            }
        },
        modifier = modifier
    )

    // Pausing a hidden tab keeps the TextureView, engine and uploaded models alive.
    DisposableEffect(renderer, lifecycleOwner, renderingEnabled) {
        val choreographer = Choreographer.getInstance()
        var frameScheduled = false

        val callback = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                frameScheduled = false
                if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
                currentOnPreRender?.invoke(renderer.getViewportWidth(), renderer.getViewportHeight())
                renderer.render()
                frameScheduled = true
                choreographer.postFrameCallback(this)
            }
        }

        fun startFrames() {
            if (renderingEnabled && !frameScheduled) {
                frameScheduled = true
                choreographer.postFrameCallback(callback)
            }
        }

        fun stopFrames() {
            if (frameScheduled) {
                choreographer.removeFrameCallback(callback)
                frameScheduled = false
            }
            renderer.pause()
        }

        val observer = object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) = startFrames()
            override fun onPause(owner: LifecycleOwner) = stopFrames()
            override fun onStop(owner: LifecycleOwner) = stopFrames()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) startFrames()

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stopFrames()
        }
    }
    DisposableEffect(renderer) {
        onDispose { renderer.release() }
    }
}
