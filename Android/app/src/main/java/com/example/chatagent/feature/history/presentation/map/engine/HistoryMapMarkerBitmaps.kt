package com.example.chatagent.feature.history.presentation.map.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.roundToInt

// 핀 마커 및 그림자 규격 (HistoryPointAssetPin 1:1 완벽 대응)
private const val ROAD_MARKER_TOTAL_WIDTH_DP = 52f
private const val ROAD_MARKER_TOTAL_HEIGHT_DP = 58.5f
private const val ROAD_PIN_WIDTH_DP = 46f
private const val ROAD_PIN_HEIGHT_DP = 57.5f
private const val ROAD_SHADOW_WIDTH_DP = 44f
private const val ROAD_SHADOW_HEIGHT_DP = 16f
private const val ROAD_SHADOW_TOP_DP = 42f

private const val HISTORY_MARKER_WIDTH_DP = 45f
private const val HISTORY_MARKER_HEIGHT_DP = 56f

internal fun createRoadClusterBitmap(
    count: Int,
    displayDensity: Float,
    markerTypeface: Typeface,
    clusterColor: Int
): Bitmap {
    val size = (44f * displayDensity).roundToInt().coerceAtLeast(1)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val center = size / 2f
    val stroke = 2f * displayDensity
    val radius = center - stroke

    canvas.drawCircle(center, center, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = clusterColor
        style = Paint.Style.FILL
    })
    canvas.drawCircle(center, center, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = stroke
    })

    val label = count.toString()
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = markerTypeface
        textSize = when {
            label.length >= 3 -> 12f * displayDensity
            label.length == 2 -> 14f * displayDensity
            else -> 15f * displayDensity
        }
    }
    val baseline = center - (textPaint.ascent() + textPaint.descent()) / 2f
    canvas.drawText(label, center, baseline, textPaint)
    return bitmap
}

internal fun createRoadPointMarkerBitmap(
    base: Bitmap,
    shadow: Bitmap?,
    pointColors: List<Int>,
    count: Int,
    displayDensity: Float,
    isSelected: Boolean = false,
    markerTypeface: Typeface
): Bitmap {
    val scaleMultiplier = if (isSelected) 1.22f else 1.0f
    val totalWidth = ((ROAD_MARKER_TOTAL_WIDTH_DP * scaleMultiplier) * displayDensity).toInt().coerceAtLeast(1)
    val totalHeight = ((ROAD_MARKER_TOTAL_HEIGHT_DP * scaleMultiplier) * displayDensity).toInt().coerceAtLeast(1)
    val result = Bitmap.createBitmap(totalWidth, totalHeight, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(result)

    val colors = pointColors.ifEmpty { listOf(Color.rgb(121, 174, 111)) }
    val primaryColor = colors.first()

    // 1. 지면 그림자 (shadow.png: 핀 끝점 착지 위치에 정확히 정렬)
    if (shadow != null) {
        val shadowW = ROAD_SHADOW_WIDTH_DP * scaleMultiplier * displayDensity
        val shadowH = ROAD_SHADOW_HEIGHT_DP * scaleMultiplier * displayDensity
        val shadowLeft = (totalWidth - shadowW) / 2f
        val shadowTop = ROAD_SHADOW_TOP_DP * scaleMultiplier * displayDensity
        canvas.drawBitmap(shadow, null, RectF(shadowLeft, shadowTop, shadowLeft + shadowW, shadowTop + shadowH), Paint(Paint.ANTI_ALIAS_FLAG))
    }

    // 2. [선택 상태] 핀 헤드 주변 발광 아우라 (Glow Aura)
    val pinW = ROAD_PIN_WIDTH_DP * scaleMultiplier * displayDensity
    val pinH = ROAD_PIN_HEIGHT_DP * scaleMultiplier * displayDensity
    val pinLeft = (totalWidth - pinW) / 2f
    val pinTop = 0f
    val pinRight = pinLeft + pinW
    val pinBottom = pinH
    val centerX = totalWidth / 2f
    val headCenterY = (13.5f * scaleMultiplier * displayDensity) + (19f * scaleMultiplier * displayDensity / 2f)

    if (isSelected) {
        val auraRadius = (ROAD_PIN_WIDTH_DP * 0.48f * scaleMultiplier * displayDensity)
        val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.shader = RadialGradient(
                centerX,
                headCenterY,
                auraRadius,
                intArrayOf(
                    Color.argb(140, Color.red(primaryColor), Color.green(primaryColor), Color.blue(primaryColor)),
                    Color.argb(55, Color.red(primaryColor), Color.green(primaryColor), Color.blue(primaryColor)),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.65f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(centerX, headCenterY, auraRadius, auraPaint)
    }

    // 3. 포인트 마커 본체 (saveLayer로 핀 영역에만 깔끔하게 Modulate/Multiply 그라데이션 채색)
    val pinLayer = canvas.saveLayer(pinLeft, pinTop, pinRight, pinBottom, null)
    canvas.drawBitmap(base, null, RectF(pinLeft, pinTop, pinRight, pinBottom), Paint(Paint.ANTI_ALIAS_FLAG))

    val gradientColors = if (colors.size >= 2) colors else listOf(primaryColor, primaryColor)
    val gradientPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.shader = LinearGradient(
            pinLeft,
            pinTop,
            pinRight,
            pinBottom,
            gradientColors.toIntArray(),
            null,
            Shader.TileMode.CLAMP
        )
        xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
    }
    canvas.drawRect(pinLeft, pinTop, pinRight, pinBottom, gradientPaint)
    canvas.restoreToCount(pinLayer)

    // 4. 내부 동그라미 (화이트 노면 유지)
    val innerRadius = (19f * scaleMultiplier * displayDensity) / 2f
    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    canvas.drawCircle(centerX, headCenterY, innerRadius, fillPaint)

    // 5. 내부 컨텐츠: 복수 기록이면 숫자, 단일 기록이면서 선택 상태면 테마 컬러 도트
    if (count > 1) {
        val luminance = (
            0.299f * Color.red(primaryColor) +
                0.587f * Color.green(primaryColor) +
                0.114f * Color.blue(primaryColor)
            ) / 255f
        val textDark = Color.rgb(30, 41, 59)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (luminance > 0.65f) textDark else primaryColor
            textAlign = Paint.Align.CENTER
            textSize = (if (count >= 100) 8f else if (count >= 10) 9.5f else 11f) * scaleMultiplier * displayDensity
            typeface = markerTypeface
        }
        val baseline = headCenterY - (textPaint.ascent() + textPaint.descent()) / 2f
        canvas.drawText(count.coerceAtMost(999).toString(), centerX, baseline, textPaint)
    } else if (isSelected) {
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = primaryColor }
        canvas.drawCircle(centerX, headCenterY, innerRadius * 0.42f, dotPaint)
    }

    return result
}

internal fun createHistoryPointMarkerBitmap(
    base: Bitmap,
    pointColors: List<Int>,
    count: Int,
    displayDensity: Float,
    isSelected: Boolean = false,
    markerTypeface: Typeface
): Bitmap {
    val scaleMultiplier = if (isSelected) 1.22f else 1.0f
    val width = ((HISTORY_MARKER_WIDTH_DP * scaleMultiplier) * displayDensity).toInt().coerceAtLeast(1)
    val height = ((HISTORY_MARKER_HEIGHT_DP * scaleMultiplier) * displayDensity).toInt().coerceAtLeast(1)
    val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(result)

    val colors = pointColors.ifEmpty { listOf(Color.rgb(121, 174, 111)) }
    val centerX = width / 2f
    val centerY = height * 0.40625f

    // 선택 시 핀 상단 헤드 주변 발광 아우라 (RadialGradient Glow)
    if (isSelected) {
        val primaryColor = colors.first()
        val auraRadius = width * 0.48f
        val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.RadialGradient(
                centerX,
                centerY,
                auraRadius,
                intArrayOf(
                    Color.argb(140, Color.red(primaryColor), Color.green(primaryColor), Color.blue(primaryColor)),
                    Color.argb(55, Color.red(primaryColor), Color.green(primaryColor), Color.blue(primaryColor)),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.65f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(centerX, centerY, auraRadius, auraPaint)
    }

    canvas.drawBitmap(base, null, android.graphics.Rect(0, 0, width, height), Paint(Paint.ANTI_ALIAS_FLAG))

    val gradientColors = if (colors.size >= 2) colors else listOf(colors.first(), colors.first())
    val gradientPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            0f,
            0f,
            width.toFloat(),
            height.toFloat(),
            gradientColors.toIntArray(),
            null,
            Shader.TileMode.CLAMP
        )
        xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
    }
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), gradientPaint)

    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    canvas.drawCircle(centerX, centerY, width * 0.1555f, fillPaint)

    if (count > 1) {
        val primaryColor = colors.first()
        val luminance = (
            0.299f * Color.red(primaryColor) +
                0.587f * Color.green(primaryColor) +
                0.114f * Color.blue(primaryColor)
            ) / 255f
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (luminance > 0.65f) Color.rgb(30, 41, 59) else primaryColor
            textAlign = Paint.Align.CENTER
            textSize = width / 6f
            typeface = markerTypeface
        }
        val baseline = centerY - (textPaint.ascent() + textPaint.descent()) / 2f
        canvas.drawText(count.coerceAtMost(99).toString(), centerX, baseline, textPaint)
    }
    return result
}
