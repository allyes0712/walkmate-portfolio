package com.example.chatagent.feature.walking.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import com.example.chatagent.designsystem.theme.AppFonts
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import com.example.chatagent.platform.rendering3d.engine.FilamentRenderer
import com.example.chatagent.platform.rendering3d.scene.Actor3DConfig
import com.example.chatagent.feature.walking.scene.PetOverlayScene
import com.example.chatagent.feature.walking.domain.WalkState
import com.google.android.filament.Filament
import com.google.android.filament.gltfio.Gltfio
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** 산책 중 앱 밖에 표시되는 드래그 가능한 3D 펫 오버레이. */
class WalkPetOverlayController(
    context: Context,
    private val selectedCharacterId: () -> String,
    private val onTapped: () -> Unit,
    private val onDismissed: () -> Unit
) {
    private val appContext = context.applicationContext
    private val windowManager = appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private val density = appContext.resources.displayMetrics.density

    private var rootView: FrameLayout? = null
    private var speechView: TextView? = null
    private var renderer: FilamentRenderer? = null
    private var scene: PetOverlayScene? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var dismissTarget: TextView? = null
    private var latestState = WalkState()
    private val motionResolver = OverlayMotionResolver()
    private var latestMotion = motionResolver.resolve(latestState)
    private var longPressTriggered = false
    private var movedBeyondTapSlop = false
    private var downRawX = 0f
    private var downRawY = 0f
    private var downWindowX = 0
    private var downWindowY = 0

    private val renderFrame = object : Runnable {
        override fun run() {
            renderer?.render()
            if (rootView != null) handler.postDelayed(this, 33L)
        }
    }

    private val startDragging = Runnable {
        if (rootView == null) return@Runnable
        longPressTriggered = true
        rootView?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        showDismissTarget()
    }

    fun update(state: WalkState) {
        latestState = state
        latestMotion = motionResolver.resolve(state)
        scene?.setMotion(
            latestMotion.gait != OverlayGait.IDLE,
            latestMotion.gait == OverlayGait.RUN,
            latestMotion.playbackRate
        )
        speechView?.text = formatStatus(state)
    }

    fun show() {
        if (rootView != null || !canDrawOverlays()) return

        try {
            Filament.init()
            Gltfio.init()

            val root = FrameLayout(appContext).apply {
                setBackgroundColor(Color.TRANSPARENT)
                isHapticFeedbackEnabled = true
            }
            val speech = TextView(appContext).apply {
                text = formatStatus(latestState)
                setTextColor(Color.rgb(48, 42, 38))
                textSize = 10.5f
                typeface = AppFonts.typeface(appContext, bold = true)
                gravity = Gravity.CENTER
                setPadding(dp(7), dp(4), dp(7), dp(4))
                background = roundedBackground(Color.argb(238, 255, 255, 255), dp(16).toFloat())
                elevation = dp(4).toFloat()
            }
            root.addView(speech, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(32),
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            ))

            val texture = TextureView(appContext).apply { isOpaque = false }
            root.addView(texture, FrameLayout.LayoutParams(
                dp(128),
                dp(128),
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ))

            val petScene = PetOverlayScene(Actor3DConfig.forCharacter(selectedCharacterId())).apply {
                setMotion(
                    latestMotion.gait != OverlayGait.IDLE,
                    latestMotion.gait == OverlayGait.RUN,
                    latestMotion.playbackRate
                )
            }
            val petRenderer = FilamentRenderer(petScene)
            root.setOnClickListener { onTapped() }
            root.setOnTouchListener(::handleTouch)

            // 모델과 말풍선만 감싸는 작은 터치 영역. 기본 위치는 왼쪽 하단에 밀착한다.
            val params = createWindowParams(dp(136), dp(156)).apply {
                gravity = Gravity.TOP or Gravity.START
                x = 0
                y = dp(12)
            }

            windowManager.addView(root, params)
            rootView = root
            speechView = speech
            scene = petScene
            renderer = petRenderer
            windowParams = params
            petRenderer.init(appContext, texture)
            handler.post(renderFrame)
        } catch (_: Exception) {
            hide()
        }
    }

    fun hide() {
        handler.removeCallbacks(startDragging)
        handler.removeCallbacks(renderFrame)
        hideDismissTarget()
        val root = rootView
        rootView = null
        speechView = null
        windowParams = null
        if (root != null) {
            try {
                windowManager.removeViewImmediate(root)
            } catch (_: Exception) { }
        }
        renderer?.release()
        renderer = null
        scene = null
        longPressTriggered = false
    }

    private fun handleTouch(view: View, event: MotionEvent): Boolean {
        val params = windowParams ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                downWindowX = params.x
                downWindowY = params.y
                longPressTriggered = false
                movedBeyondTapSlop = false
                handler.postDelayed(startDragging, 450L)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val moved = abs(event.rawX - downRawX) + abs(event.rawY - downRawY)
                if (!longPressTriggered && moved > dp(12)) {
                    movedBeyondTapSlop = true
                    handler.removeCallbacks(startDragging)
                }
                if (longPressTriggered) {
                    val metrics = appContext.resources.displayMetrics
                    params.x = (downWindowX + event.rawX - downRawX).roundToInt()
                        .coerceIn(0, (metrics.widthPixels - params.width).coerceAtLeast(0))
                    params.y = (downWindowY + event.rawY - downRawY).roundToInt()
                        .coerceIn(0, (metrics.heightPixels - params.height).coerceAtLeast(0))
                    try {
                        windowManager.updateViewLayout(view, params)
                    } catch (_: Exception) { }
                    updateDismissTargetHighlight(event.rawX, event.rawY)
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                handler.removeCallbacks(startDragging)
                if (longPressTriggered && isInsideDismissZone(event.rawX, event.rawY)) {
                    hide()
                    onDismissed()
                } else {
                    hideDismissTarget()
                    if (!longPressTriggered && !movedBeyondTapSlop) {
                        view.performClick()
                    }
                    longPressTriggered = false
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(startDragging)
                hideDismissTarget()
                longPressTriggered = false
                movedBeyondTapSlop = false
                return true
            }
        }
        return false
    }

    private fun showDismissTarget() {
        if (dismissTarget != null) return
        val target = TextView(appContext).apply {
            text = "여기에 놓아 숨기기"
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = AppFonts.typeface(appContext, bold = true)
            gravity = Gravity.CENTER
            background = roundedBackground(Color.argb(205, 80, 80, 80), dp(28).toFloat())
        }
        val params = createWindowParams(dp(154), dp(54)).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(18)
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        try {
            windowManager.addView(target, params)
            dismissTarget = target
        } catch (_: Exception) { }
    }

    private fun updateDismissTargetHighlight(rawX: Float, rawY: Float) {
        val inside = isInsideDismissZone(rawX, rawY)
        dismissTarget?.background = roundedBackground(
            if (inside) Color.argb(235, 229, 72, 77) else Color.argb(205, 80, 80, 80),
            dp(28).toFloat()
        )
    }

    private fun hideDismissTarget() {
        dismissTarget?.let {
            try {
                windowManager.removeViewImmediate(it)
            } catch (_: Exception) { }
        }
        dismissTarget = null
    }

    private fun isInsideDismissZone(rawX: Float, rawY: Float): Boolean {
        val metrics = appContext.resources.displayMetrics
        return abs(rawX - metrics.widthPixels / 2f) <= dp(110) &&
            rawY >= metrics.heightPixels - dp(145)
    }

    private fun createWindowParams(width: Int, height: Int): WindowManager.LayoutParams {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        return WindowManager.LayoutParams(
            width,
            height,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
    }

    private fun canDrawOverlays(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(appContext)

    private fun formatStatus(state: WalkState): String {
        val distance = if (state.totalDistanceMeters >= 1000f) {
            String.format(Locale.KOREA, "%.2fkm", state.totalDistanceMeters / 1000f)
        } else {
            "${state.totalDistanceMeters.roundToInt()}m"
        }
        val hours = state.durationSeconds / 3600
        val minutes = (state.durationSeconds % 3600) / 60
        val seconds = state.durationSeconds % 60
        val time = if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds)
        else "%02d:%02d".format(minutes, seconds)
        return if (state.isPaused) "$distance · $time 일시정지" else "$distance · $time 기록 중…"
    }

    private fun roundedBackground(color: Int, radius: Float) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(color)
        cornerRadius = radius
    }

    private fun dp(value: Int): Int = (value * density).roundToInt()
}
